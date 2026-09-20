import asyncio
import unittest
from unittest.mock import patch
import main
from test_bedrock_changes import _snapshot
from bedrock_combat import BedrockCombatEngine

class ReleaseTests(unittest.TestCase):
    def test_current_score_without_permission(self):
        for version, expected in ((1, 0.0), (2, 0.999)):
            main._player_probs.clear()
            body = main.AnalyzeBody(frames=[{"yaw": 0, "pitch": 0}]*60, check_type="combat", decision_version=version)
            with patch.object(main.sub_manager, "check_server", return_value={"allowed": True}), patch.object(main.sub_manager, "bind_ip"), patch.object(main.analytics_db, "log"), patch.object(main.engine, "analyze", return_value={"probability": 0.999, "no_model": False}):
                result = asyncio.run(main.analyze(body, None, {"token": "test", "license_hash": "test"}))
            self.assertEqual(result["probability"], expected)
            self.assertFalse(result["flagged"])
            self.assertEqual(result["decision_version"], version)

    def test_hitbox_intersection(self):
        self.assertTrue(BedrockCombatEngine._intersects_target(_snapshot(1, 0)))
        self.assertFalse(BedrockCombatEngine._intersects_target(_snapshot(1, 60)))
        self.assertFalse(BedrockCombatEngine._intersects_target(_snapshot(1, 180)))
        edge = _snapshot(1, 5)
        self.assertTrue(BedrockCombatEngine._intersects_target(edge))

    def test_vertical_angle_is_not_yaw_distance(self):
        snap = _snapshot(1, 180)
        snap.pitch = -90
        snap.target.bounding_box.min_y = 70
        snap.target.bounding_box.max_y = 72
        snap.target.bounding_box.min_z = -0.3
        snap.target.bounding_box.max_z = 0.3
        frame = BedrockCombatEngine(start_cleanup=False)._prepare_frame(snap, 1.0)
        self.assertLess(frame.angular_error, 0.001)

if __name__ == "__main__":
    unittest.main()
