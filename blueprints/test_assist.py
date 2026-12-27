# /// script
# requires-python = ">=3.14,<3.15"
# dependencies = [
#     "homeassistant==2026.12.3", "gazetteer-matcher==1.1.0",
#     "hassil==3.13.1", "home-assistant-intents==2026.12.1",
# ]
# ///
"""Run with uv run blueprints/test_assist.py. No live account or writes."""

import asyncio
import tempfile
import unittest
from datetime import datetime
from pathlib import Path
from unittest.mock import patch
from zoneinfo import ZoneInfo

from hassil import Intents, recognize
from homeassistant.components.automation.config import AUTOMATION_BLUEPRINT_SCHEMA, PLATFORM_SCHEMA
from homeassistant.components.blueprint import Blueprint, BlueprintInputs
from homeassistant.components.conversation.trigger import TRIGGER_SCHEMA
from homeassistant.core import Context, HomeAssistant
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.script import Script
from homeassistant.util.yaml import load_yaml


class AssistTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.hass = HomeAssistant(directory.name)
        self.calls = []
        self.fail = False
        self.started = asyncio.Event()
        self.proceed = asyncio.Event()
        self.proceed.set()

        async def create(call):
            self.calls.append(dict(call.data))
            self.started.set()
            await self.proceed.wait()
            if self.fail:
                raise HomeAssistantError("Created task 7 but failed to save points")

        self.hass.services.async_register("donetick", "create_task", create)
        self.configure()

    def configure(self, **options):
        path = Path(__file__).with_name("donetick_assist.yaml")
        blueprint = Blueprint(load_yaml(path), expected_domain="automation",
                              schema=AUTOMATION_BLUEPRINT_SCHEMA)
        inputs = {"integration": "circle", "members": {"Adam": "adam123", "Mary Jane": "mj"}, **options}
        instance = BlueprintInputs(blueprint, {"use_blueprint": {"input": inputs}})
        instance.validate()
        config = PLATFORM_SCHEMA(instance.async_substitute())
        trigger, = config["triggers"]
        commands = TRIGGER_SCHEMA(trigger)["command"]
        self.intents = Intents.from_dict({
            "language": "en",
            "lists": {"request": {"wildcard": True}},
            "intents": {"Add": {"data": [{"sentences": commands}]}},
        })
        self.script = Script(self.hass, config["actions"], "Test", "automation",
                             script_mode=config["mode"])

    async def say(self, sentence):
        match = recognize(sentence, self.intents)
        self.assertIsNotNone(match)
        slots = {name: entity.value.strip() for name, entity in match.entities.items()}
        result = await self.script.async_run({"trigger": {"slots": slots}}, context=Context())
        return result.conversation_response if result else None

    async def test_basic(self):
        response = await self.say("Add water the plants to Donetick")
        self.assertEqual(self.calls, [{"name": "water the plants", "config_entry_id": "circle"}])
        self.assertEqual(response, "Added water the plants to Donetick.")

    async def test_name_and_points(self):
        self.configure(allow_points=True)
        for person, user, amount, expected in [
            ("Adam", "adam123", "10 points", 10),
            ("MARY Jane", "mj", "one point", 1),
            ("adam", "adam123", "zero points", 0),
            ("Adam", "adam123", "100 points", 100),
        ]:
            with self.subTest(amount=amount):
                response = await self.say(f"Add wash the dishes for {person} worth {amount} to Donetick")
                self.assertEqual(self.calls.pop(), {
                    "name": "wash the dishes", "config_entry_id": "circle",
                    "assigned_to_username": user, "points": expected,
                })
                self.assertIn(f"for {person} worth {expected} point", response)
        self.assertFalse(self.calls)

    async def test_dates(self):
        self.configure(allow_points=True)
        instant = datetime(2026, 12, 31, 23, 59, tzinfo=ZoneInfo("America/New_York"))
        with patch("homeassistant.util.dt.now", return_value=instant):
            await self.say("Add feed the cat for Anyone today to Donetick")
            await self.say("Add groceries for Adam due tomorrow worth five points to Donetick")
        self.assertEqual(self.calls, [
            {"name": "feed the cat", "config_entry_id": "circle", "assigned_to": None,
             "due_date": "2026-12-31"},
            {"name": "groceries", "config_entry_id": "circle", "assigned_to_username": "adam123",
             "due_date": "2027-01-01", "points": 5},
        ])

    async def test_bad_points(self):
        self.assertIn("disabled", await self.say("Add dishes worth 5 points to Donetick"))
        self.configure(allow_points=True)
        for amount in ["-1", "0.5", "two hundred", "101", "1e2", "five hundred"]:
            with self.subTest(amount=amount):
                response = await self.say(f"Add dishes worth {amount} points to Donetick")
                self.assertFalse(response.startswith("Added"))
        self.assertFalse(self.calls)

    async def test_ambiguous_or_unknown(self):
        self.assertIsNone(recognize("Add water the plants to my list", self.intents))
        for request in ["chores for Kate", "chores for Adam for Adam", "chores due Monday",
                        "chores worth ten", "chores for", "for Adam", "worth 5 points",
                        "chores today tomorrow", "chores for Adam tomorrow due today"]:
            with self.subTest(request=request):
                response = await self.say(f"Add {request} to Donetick")
                self.assertFalse(response.startswith("Added"))
        for members in [{"Adam": "adam", "ADAM": "adam2"}, {"Adam": "wrong/account"}, {"Adam": 7}]:
            self.configure(members=members)
            self.assertIn("couldn't match", await self.say("Add chores for Adam to Donetick"))
        self.assertFalse(self.calls)

    async def test_overlapping_commands(self):
        self.proceed.clear()
        sentence = "Add 007 to Donetick"
        first = asyncio.create_task(self.say(sentence))
        await asyncio.wait_for(self.started.wait(), timeout=3)
        try:
            with self.assertLogs(level="WARNING"):
                self.assertIsNone(await self.say(sentence))
        finally:
            self.proceed.set()
        self.assertIn("Added 007", await first)
        self.assertEqual(self.calls, [{"name": "007", "config_entry_id": "circle"}])

    async def test_partial_failure(self):
        self.fail = True
        self.configure(allow_points=True)
        with self.assertLogs(level="ERROR"):
            response = await self.say("Add chores for Adam worth 5 points to Donetick")
        self.assertEqual(len(self.calls), 1)
        self.assertIn("Check Donetick", response)
        self.assertNotIn("Added", response)


if __name__ == "__main__":
    unittest.main()
