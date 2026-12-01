"""Bounded, ephemeral transport state. The Studio remains the document authority."""
from collections import deque
from dataclasses import dataclass, field
from hashlib import sha256
import hmac
import secrets
from threading import RLock
import time


class RelayError(Exception):
    def __init__(self, status, message):
        self.status = status
        super().__init__(message)


@dataclass
class Session:
    host_token: str
    presenter_token: str
    updated: float
    state: dict = field(default_factory=dict)
    events: deque = field(default_factory=lambda: deque(maxlen=2000))
    sequence: int = 0
    rate: dict = field(default_factory=dict)


class SessionStore:
    def __init__(self, clock=time.monotonic, limit=32, ttl=4 * 60 * 60):
        self.clock, self.limit, self.ttl = clock, limit, ttl
        self.sessions = {}
        self.lock = RLock()

    def _session(self, session_id):
        session = self.sessions.get(session_id)
        if session is None or self.clock() - session.updated > self.ttl:
            self.sessions.pop(session_id, None)
            raise RelayError(404, "Session expired or unavailable")
        return session

    @staticmethod
    def _authorize(actual, expected):
        if not actual or not hmac.compare_digest(actual, expected):
            raise RelayError(403, "Invalid session capability")

    def publish(self, session_id, token, payload):
        with self.lock:
            now = self.clock()
            for expired in [key for key, item in self.sessions.items() if now - item.updated > self.ttl]:
                del self.sessions[expired]
            if session_id not in self.sessions:
                if len(self.sessions) >= self.limit:
                    raise RelayError(503, "Relay is full")
                presenter = payload.get("presenterToken", "")
                if len(token) < 32 or not isinstance(presenter, str) or len(presenter) < 32:
                    raise RelayError(400, "Invalid capability")
                self.sessions[session_id] = Session(token, presenter, now)
            session = self._session(session_id)
            self._authorize(token, session.host_token)
            state = payload.get("state")
            if not isinstance(state, dict):
                raise RelayError(400, "Invalid state")
            ack = payload.get("ack", 0)
            if not isinstance(ack, int) or ack < 0 or ack > session.sequence:
                raise RelayError(400, "Invalid acknowledgement")
            while session.events and session.events[0]["id"] <= ack:
                session.events.popleft()
            session.state, session.updated = state, now
            return {"events": list(session.events)}

    def read(self, session_id, presenter_token=""):
        with self.lock:
            session = self._session(session_id)
            state = dict(session.state)
            # Speaker notes never reach an unauthenticated audience device.
            if not presenter_token or not hmac.compare_digest(presenter_token, session.presenter_token):
                state.pop("notes", None)
            return state

    def submit(self, session_id, presenter_token, voter, payload):
        with self.lock:
            session = self._session(session_id)
            action = payload.get("action")
            speaker = {"next", "previous", "blackout", "whiteout", "timer", "resetTimer"}
            audience = {"question", "upvote", "vote", "reaction"}
            if action in speaker:
                self._authorize(presenter_token, session.presenter_token)
            elif action not in audience:
                raise RelayError(400, "Unknown action")
            now = self.clock()
            if voter not in session.rate and len(session.rate) >= 4000:
                raise RelayError(429, "Audience capacity reached")
            taps = session.rate.setdefault(voter, deque())
            while taps and now - taps[0] > 10:
                taps.popleft()
            if len(taps) >= 20:
                raise RelayError(429, "Please slow down")
            if len(session.rate) > 4000:
                session.rate = {key: values for key, values in session.rate.items() if values and now - values[-1] < 60}
            taps.append(now)
            if len(session.events) >= session.events.maxlen:
                raise RelayError(503, "Presenter is not consuming events")
            event = {"action": action, "voter": voter}
            for key, limit in (("author", 60), ("text", 500), ("questionId", 100), ("reaction", 10)):
                value = payload.get(key)
                if isinstance(value, str):
                    event[key] = value[:limit]
            for key in ("slide", "option"):
                value = payload.get(key)
                if isinstance(value, int) and 0 <= value <= 100_000:
                    event[key] = value
            session.sequence += 1
            event["id"] = session.sequence
            session.events.append(event)
            return {"accepted": True}

    def close(self, session_id, token):
        with self.lock:
            session = self._session(session_id)
            self._authorize(token, session.host_token)
            del self.sessions[session_id]

    @staticmethod
    def voter_key(cookie):
        value = cookie if cookie and len(cookie) == 48 and all(c in "0123456789abcdef" for c in cookie) else secrets.token_hex(24)
        return value, sha256(value.encode()).hexdigest()
