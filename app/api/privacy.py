from starlette.responses import JSONResponse
from starlette.types import ASGIApp, Message, Receive, Scope, Send


class IncidentPrivacyMiddleware:
    def __init__(self, app: ASGIApp):
        self.app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send):
        if scope["type"] != "http" or not scope["path"].startswith("/api/v1/incidents"):
            await self.app(scope, receive, send)
            return

        async def private_send(message: Message):
            if message["type"] == "http.response.start":
                headers = [
                    (name, value)
                    for name, value in message.get("headers", [])
                    if name.lower() != b"cache-control"
                ]
                message = {**message, "headers": [*headers, (b"cache-control", b"no-store")]}
            await send(message)

        if scope["method"] in ("POST", "PATCH"):
            body = bytearray()
            while True:
                chunk = await receive()
                if chunk["type"] == "http.disconnect":
                    return
                body.extend(chunk.get("body", b""))
                if len(body) > 16_384:
                    response = JSONResponse({"detail": "Request body too large"}, status_code=413)
                    await response(scope, receive, private_send)
                    return
                if not chunk.get("more_body", False):
                    break
            pending = True

            async def read_once():
                nonlocal pending
                if pending:
                    pending = False
                    return {"type": "http.request", "body": bytes(body)}
                return await receive()

            await self.app(scope, read_once, private_send)
            return
        await self.app(scope, receive, private_send)
