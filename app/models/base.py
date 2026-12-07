from sqlalchemy import MetaData
from sqlalchemy.orm import DeclarativeBase

from app.database import BACKEND_SCHEMA


class Base(DeclarativeBase):
    metadata = MetaData(schema=BACKEND_SCHEMA)
