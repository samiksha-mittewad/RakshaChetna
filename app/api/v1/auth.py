from uuid import UUID

from fastapi import APIRouter, Response
from pydantic import BaseModel

from app.api.dependencies import CurrentUser

router = APIRouter(prefix="/auth", tags=["Authentication"])


class Me(BaseModel):
    user_id: UUID


@router.get(
    "/me",
    responses={
        401: {"description": "Invalid credentials"},
        503: {"description": "Authentication unavailable"},
    },
)
def me(user: CurrentUser, response: Response) -> Me:
    response.headers["Cache-Control"] = "no-store"
    return Me(user_id=user.user_id)
