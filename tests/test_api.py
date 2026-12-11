import sys
import unittest
from pathlib import Path
from unittest.mock import patch

PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT / "api"))

import app as service


class StubCursor:
    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc_value, traceback):
        return False

    def execute(self, query, values):
        pass


class StubConnection:
    def cursor(self):
        return StubCursor()

    def commit(self):
        pass

    def close(self):
        pass


class ApiTests(unittest.TestCase):
    def setUp(self):
        self.database = patch.object(service, "get_db", return_value=StubConnection())
        self.database.start()
        self.client = service.app.test_client()

    def tearDown(self):
        self.database.stop()

    def test_test_route(self):
        response = self.client.get("/test")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_json(), {"reply": r"Line1\nLine2"})

    def test_crop_recommendation(self):
        response = self.client.post(
            "/recommend-crop",
            json={
                "N": 90,
                "P": 42,
                "K": 43,
                "temperature": 20.8,
                "humidity": 82,
                "ph": 6.5,
                "rainfall": 202.9,
            },
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_json()["recommended_crop"], "rice")

    def test_crop_recommendation_requires_numeric_inputs(self):
        response = self.client.post("/recommend-crop", json={})

        self.assertEqual(response.status_code, 400)

    def test_fertilizer_recommendation(self):
        response = self.client.post(
            "/recommend-fertilizer",
            json={
                "Temparature": 26,
                "Humidity": 52,
                "Moisture": 38,
                "Soil Type": "Loamy",
                "Crop Type": "Maize",
                "Nitrogen": 37,
                "Potassium": 0,
                "Phosphorous": 0,
            },
        )

        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.get_json()["fertilizer"])

    def test_crop_requirements_lookup_is_case_insensitive(self):
        response = self.client.post("/crop-requirements", json={"crop_name": "rice"})

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_json()["crop"], "Rice")

    def test_chat_reports_missing_api_key(self):
        with patch.object(service, "GEMINI_API_KEY", None):
            response = self.client.post("/chat", json={"message": "test"})

        self.assertEqual(response.status_code, 503)


if __name__ == "__main__":
    unittest.main()
