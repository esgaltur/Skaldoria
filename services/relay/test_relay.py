import unittest
from session_store import RelayError, SessionStore


class SessionStoreTest(unittest.TestCase):
    def setUp(self):
        self.now = 10
        self.store = SessionStore(clock=lambda: self.now)
        self.owner = "h" * 36
        self.presenter = "p" * 36
        self.state = {"title": "Slides", "notes": "Private speaker notes", "slideIndex": 0}
        self.store.publish("session", self.owner, {"presenterToken": self.presenter, "state": self.state})

    def test_audience_never_receives_notes(self):
        self.assertNotIn("notes", self.store.read("session"))
        self.assertNotIn("notes", self.store.read("session", "invalid"))
        self.assertEqual("Private speaker notes", self.store.read("session", self.presenter)["notes"])

    def test_remote_control_requires_capability(self):
        with self.assertRaises(RelayError) as failure:
            self.store.submit("session", "", "device", {"action": "next"})
        self.assertEqual(403, failure.exception.status)
        self.store.submit("session", self.presenter, "device", {"action": "next"})

    def test_events_repeat_until_acknowledged_then_are_removed(self):
        self.store.submit("session", "", "device", {"action": "vote", "slide": 0, "option": 1})
        payload = {"state": self.state, "ack": 0}
        first = self.store.publish("session", self.owner, payload)["events"]
        self.assertEqual(first, self.store.publish("session", self.owner, payload)["events"])
        self.assertEqual(1, first[0]["id"])
        payload["ack"] = 1
        self.assertEqual([], self.store.publish("session", self.owner, payload)["events"])

    def test_untrusted_inputs_are_bounded(self):
        self.store.submit("session", "", "device", {"action": "question", "text": "x" * 2000})
        events = self.store.publish("session", self.owner, {"state": self.state})["events"]
        self.assertEqual(500, len(events[0]["text"]))
        for _ in range(19):
            self.store.submit("session", "", "device", {"action": "reaction"})
        with self.assertRaises(RelayError) as failure:
            self.store.submit("session", "", "device", {"action": "reaction"})
        self.assertEqual(429, failure.exception.status)

    def test_only_owner_can_close_and_sessions_expire(self):
        with self.assertRaises(RelayError):
            self.store.close("session", self.presenter)
        self.now += 4 * 60 * 60 + 1
        with self.assertRaises(RelayError) as failure:
            self.store.read("session")
        self.assertEqual(404, failure.exception.status)

    def test_no_sessions_are_evicted_to_admit_another_host(self):
        self.store.limit = 1
        with self.assertRaises(RelayError) as failure:
            self.store.publish("other", self.owner, {"presenterToken": self.presenter, "state": {}})
        self.assertEqual(503, failure.exception.status)
        self.assertEqual("Slides", self.store.read("session")["title"])


if __name__ == "__main__":
    unittest.main()
