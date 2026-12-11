from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException
from fastapi.security import HTTPAuthorizationCredentials
from sqlalchemy import select
from sqlalchemy.dialects.postgresql import insert

from app.api.dependencies import CurrentUser, bearer, get_auth_provider
from app.api.incident_dependencies import OwnerSession
from app.models.community import Profile
from app.schemas.community import ProfilePatch, ProfileView, Verification
from app.services.auth import AuthUnavailable, InvalidToken
from app.services.supabase_auth import SupabaseAuth

router = APIRouter(tags=["Profile"])
Credentials = Annotated[HTTPAuthorizationCredentials | None, Depends(bearer)]
Provider = Annotated[SupabaseAuth | None, Depends(get_auth_provider)]


def account_identity(
    user: CurrentUser, credentials: Credentials, provider: Provider
) -> Verification:
    if credentials is None:
        raise HTTPException(401, "Invalid or missing credentials")
    try:
        if provider is None:
            raise AuthUnavailable
        data = provider.get_account(credentials.credentials, user.user_id)
    except InvalidToken:
        raise HTTPException(401, "User identity rejected", {"WWW-Authenticate": "Bearer"}) from None
    except AuthUnavailable:
        raise HTTPException(503, "Identity provider unavailable") from None
    return Verification(
        user_id=user.user_id,
        email=data.get("email") or None,
        phone=data.get("phone") or None,
        email_verified=bool(data.get("email") and data.get("email_confirmed_at")),
        phone_verified=bool(data.get("phone") and data.get("phone_confirmed_at")),
    )


Account = Annotated[Verification, Depends(account_identity)]


@router.get("/auth/verification", response_model=Verification)
def get_verification(account: Account):
    return account


def profile_fields(db: OwnerSession, user: CurrentUser) -> dict:
    record = db.scalars(select(Profile).where(Profile.owner_id == user.user_id)).one_or_none()
    return (
        {}
        if record is None
        else {field: getattr(record, field) for field in ProfilePatch.model_fields}
    )


@router.get("/profile", response_model=ProfileView)
def get_profile(
    user: CurrentUser,
    account: Account,
    db: OwnerSession,
    credentials: Credentials,
    provider: Provider,
):
    fields = profile_fields(db, user)
    if not fields and credentials is not None and provider is not None:
        try:
            legacy = provider.get_legacy_profile(credentials.credentials, user.user_id)
            name = legacy.get("full_name")
            if isinstance(name, str) and 1 <= len(name.strip()) <= 120:
                fields["full_name"] = name.strip()
            if isinstance(legacy.get("share_location_on_sos"), bool):
                fields["share_location_on_sos"] = legacy["share_location_on_sos"]
        except AuthUnavailable:
            # Legacy display name is optional; authoritative account checks already passed.
            pass
    return ProfileView(account=account, **fields)


@router.patch("/profile", response_model=ProfileView)
def update_profile(
    body: ProfilePatch,
    user: CurrentUser,
    account: Account,
    db: OwnerSession,
    credentials: Credentials,
    provider: Provider,
):
    updates = body.model_dump(exclude_unset=True)
    if not updates:
        return get_profile(user, account, db, credentials, provider)
    existing = get_profile(user, account, db, credentials, provider)
    defaults = existing.model_dump(exclude={"account"}) | updates
    query = insert(Profile).values(owner_id=user.user_id, **defaults)
    db.execute(query.on_conflict_do_update(index_elements=["owner_id"], set_=updates))
    return ProfileView(account=account, **profile_fields(db, user))
