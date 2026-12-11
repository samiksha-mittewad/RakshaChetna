import json
from threading import Lock
from time import monotonic
from uuid import UUID

import httpx
import jwt

from app.services.auth import AuthUnavailable, InvalidToken, VerifiedUser

ALGORITHMS = frozenset({"ES256", "RS256"})
CACHE_TTL = 300
REFRESH_INTERVAL = 5
MAX_RESPONSE_BYTES = 128 * 1024


class SupabaseAuth:
    def __init__(self, url, issuer, audience, client: httpx.Client, publishable_key=None):
        self._url = url.rstrip("/") + "/auth/v1"
        self._origin = url.rstrip("/")
        self._issuer = issuer
        self._audience = audience
        self._client = client
        self._publishable_key = publishable_key
        self._keys: dict[tuple[str, str], jwt.PyJWK] = {}
        self._expires = 0.0
        self._next_refresh = 0.0
        self._refresh_failed = False
        self._lock = Lock()

    def get_account(self, token: str, user_id: UUID) -> dict:
        if not self._publishable_key:
            raise AuthUnavailable
        headers = {"Authorization": f"Bearer {token}", "apikey": self._publishable_key}
        account = self._get("/user", headers, reject_token=True)
        if account.get("id") != str(user_id) or account.get("is_anonymous"):
            raise InvalidToken("subject_mismatch")
        return account

    def get_legacy_profile(self, token: str, user_id: UUID) -> dict:
        if not self._publishable_key:
            raise AuthUnavailable
        headers = {"Authorization": f"Bearer {token}", "apikey": self._publishable_key}
        fields = {}
        for table, column in (
            ("profiles", "full_name"),
            ("safety_preferences", "share_location_on_sos"),
        ):
            try:
                response = self._client.get(
                    self._origin + f"/rest/v1/{table}",
                    headers=headers,
                    params={"select": column, "user_id": f"eq.{user_id}", "limit": 1},
                )
                rows = response.json()
                if response.status_code == 200 and isinstance(rows, list):
                    if rows and isinstance(rows[0], dict):
                        fields[column] = rows[0].get(column)
            except httpx.HTTPError, ValueError:
                continue
        return fields

    def _get(self, path: str, headers=None, *, reject_token=False) -> dict:
        try:
            with self._client.stream("GET", self._url + path, headers=headers) as response:
                if reject_token and response.status_code in (400, 401, 403, 422):
                    raise InvalidToken("supabase_rejected_token")
                if response.status_code != 200:
                    raise AuthUnavailable
                body = bytearray()
                for chunk in response.iter_bytes(chunk_size=4096):
                    body.extend(chunk)
                    if len(body) > MAX_RESPONSE_BYTES:
                        raise AuthUnavailable
                data = json.loads(body)
        except httpx.HTTPError, ValueError:
            raise AuthUnavailable from None
        if not isinstance(data, dict):
            raise AuthUnavailable
        return data

    def _fetch_keys(self) -> dict[tuple[str, str], jwt.PyJWK]:
        keys = self._get("/.well-known/jwks.json").get("keys")
        if not isinstance(keys, list) or len(keys) > 32:
            raise AuthUnavailable
        parsed = {}
        for key in keys:
            if not isinstance(key, dict):
                raise AuthUnavailable
            algorithm, kid = key.get("alg"), key.get("kid")
            if not isinstance(algorithm, str) or algorithm not in ALGORITHMS:
                continue
            if not isinstance(kid, str) or not kid or len(kid) > 256:
                raise AuthUnavailable
            if key.get("use", "sig") != "sig":
                continue
            if (kid, algorithm) in parsed:
                raise AuthUnavailable
            try:
                parsed[kid, algorithm] = jwt.PyJWK.from_dict(key, algorithm=algorithm)
            except jwt.PyJWTError, ValueError, TypeError:
                raise AuthUnavailable from None
        return parsed

    def _key(self, kid: str, algorithm: str) -> jwt.PyJWK:
        with self._lock:
            now = monotonic()
            key = self._keys.get((kid, algorithm))
            if key is not None and now < self._expires:
                return key
            if now >= self._next_refresh:
                try:
                    self._keys = self._fetch_keys()
                except AuthUnavailable:
                    self._refresh_failed = True
                    raise
                else:
                    self._refresh_failed = False
                    self._expires = monotonic() + CACHE_TTL
                finally:
                    self._next_refresh = monotonic() + REFRESH_INTERVAL
            if self._refresh_failed:
                raise AuthUnavailable
            key = self._keys.get((kid, algorithm))
            if key is None:
                raise InvalidToken("unknown_signing_key")
            return key

    def verify(self, token: str) -> VerifiedUser:
        if len(token) > 8192:
            raise InvalidToken("token_too_large")
        try:
            header = jwt.get_unverified_header(token)
            algorithm = header.get("alg")
            if algorithm == "HS256":
                if self._publishable_key is None:
                    raise InvalidToken("legacy_publishable_key_missing")
                remote_user = self._get(
                    "/user",
                    {"Authorization": f"Bearer {token}", "apikey": self._publishable_key},
                    reject_token=True,
                )
                if remote_user.get("role") != "authenticated" or remote_user.get("is_anonymous"):
                    raise InvalidToken("user_role_rejected")
                # Supabase verified this exact token before its claims are used.
                claims = self._claims(token, algorithm, None, verify_signature=False)
                if UUID(remote_user["id"]) != UUID(claims["sub"]):
                    raise InvalidToken("subject_mismatch")
            elif isinstance(algorithm, str) and algorithm in ALGORITHMS:
                kid = header.get("kid")
                if not isinstance(kid, str) or not kid or len(kid) > 256:
                    raise InvalidToken("invalid_key_id")
                claims = self._claims(token, algorithm, self._key(kid, algorithm))
            else:
                raise InvalidToken("unsupported_algorithm")
            if (
                claims.get("role") != "authenticated"
                or claims.get("is_anonymous", False) is not False
            ):
                raise InvalidToken("user_role_rejected")
            return VerifiedUser(UUID(claims["sub"]))
        except jwt.ExpiredSignatureError:
            raise InvalidToken("token_expired") from None
        except jwt.InvalidIssuerError:
            raise InvalidToken("issuer_mismatch") from None
        except jwt.InvalidAudienceError:
            raise InvalidToken("audience_mismatch") from None
        except jwt.InvalidSignatureError:
            raise InvalidToken("signature_invalid") from None
        except jwt.PyJWTError:
            raise InvalidToken("invalid_jwt_or_claims") from None
        except ValueError, TypeError, KeyError, AttributeError, OverflowError:
            raise InvalidToken("invalid_subject_or_claims") from None

    def _claims(self, token, algorithm, key, *, verify_signature=True):
        return jwt.decode(
            token,
            key=key,
            algorithms=[algorithm],
            issuer=self._issuer,
            audience=self._audience,
            options={
                "require": ["iss", "aud", "exp", "sub", "role"],
                "verify_signature": verify_signature,
                "verify_iss": True,
                "verify_aud": True,
                "verify_exp": True,
                "verify_nbf": True,
                "verify_iat": True,
                "verify_sub": True,
            },
        )
