"""Plain data shapes used everywhere in Stage 0 (no network, carbs only)."""
from datetime import datetime
from typing import Literal, Optional
from pydantic import BaseModel, Field

class Modifier(BaseModel):
    text: str                                   # exactly as printed on the receipt
    action: Literal["remove", "add", "choice"]  # remove = "No X", add = "Add X"/sauce/extra, choice = flavor/size pick
    count: int = 1                              # e.g. 2 lines of "Tangy BBQ Dipping Sauce" -> count 2

class Item(BaseModel):
    name: str
    qty: int
    qty_source: Literal["printed", "implicit"] = "printed"
    modifiers: list[Modifier] = Field(default_factory=list)
    parent: Optional[str] = None                # set for parts of a meal/combo

class Order(BaseModel):
    message_id: str
    chain: str
    store: str
    local_time: datetime                        # timezone-aware; America/Boise is the example zone
    tz: str = "America/Boise"
    time_source: Literal["receipt", "email_sent_time"]
    order_number: Optional[str]
    items: list[Item]
