"""Checks the evidence validator's rejection rules, not Minecraft behavior."""
import tempfile
from pathlib import Path
import unittest
from proxy_evidence import inspect_evidence, MOVEMENT


class ProxyEvidenceTest(unittest.TestCase):
    def setUp(self):
        output = Path(__file__).resolve().parents[2] / "build/proxy-evidence-tests"
        output.mkdir(parents=True, exist_ok=True)
        self.directory = tempfile.TemporaryDirectory(dir=output)
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.write("proxy/stdout.log", "\n".join(
            f"[proxy-acceptance] CONNECTED NlsAcceptance {name} event={i}"
            for i, name in enumerate(["a", "b", "a", "b", "a", "a"])) + "\n" + "\n".join(
            f"[proxy-acceptance] TRANSFER_RESULT {name} SUCCESS" for name in ["b", "a", "b", "a"]))
        for name in ("a", "b"):
            self.write(f"backend-{name}/stdout.log", f"IDENTITY NlsAcceptance -> OK {name} uuid 0 80 0")
        self.write("client/assertions.txt", "PASS\n")
        self.write("client/transfers.tsv", "TRANSFER_COMPLETE\n" * 4)
        self.write("client/channels.tsv", "\n".join(
            f"0\t{i}\t{event}\tstage\tlocal\t/127.0.0.1:25565"
            for i, event in [(1, "ACTIVE"), (1, "CLOSED"), (2, "ACTIVE"), (2, "CLOSED"), (3, "ACTIVE")]))
        self.write("client/packets.tsv", "\n".join(f"0\t{i}\tPLAY\tPosRot\tfalse\tNONE" for i in (1, 2, 3)))
        for name in ("PROXY_TO_B_ON", "PROXY_TO_A_ON", "PROXY_TO_B_OFF", "PROXY_TO_A_OFF"):
            self.write(f"client/screenshots/{name}.png", "x" * 101)

    def write(self, path, content):
        destination = self.root / path
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(content, encoding="utf-8")

    def test_requires_all_independent_evidence(self):
        self.assertTrue(inspect_evidence(self.root)["passed"])
        self.write("backend-b/stdout.log", "")
        self.assertFalse(inspect_evidence(self.root)["passed"])

    def test_rejects_every_early_movement_subtype_including_posrot(self):
        for subtype in MOVEMENT:
            with self.subTest(subtype=subtype):
                self.write("client/packets.tsv", f"0\t1\tTRANSFER\t{subtype}\ttrue\tLOAD_NEW_WORLD")
                result = inspect_evidence(self.root)
                self.assertFalse(result["checks"]["noMovementSubtypeDuringPlaceholder"])
                self.assertEqual(1, len(result["earlyMovement"]))

    def test_rejects_accumulated_behavior_failure(self):
        self.write("client/failures.tsv", "0\tPROXY_TO_B_ON: retained chat missing\n")
        self.assertFalse(inspect_evidence(self.root)["checks"]["behaviorAssertionsPassed"])

    def test_rejects_failed_public_api_transfer(self):
        path = self.root / "proxy/stdout.log"
        path.write_text(path.read_text().replace("TRANSFER_RESULT b SUCCESS", "TRANSFER_RESULT b CONNECTION_CANCELLED", 1))
        self.assertFalse(inspect_evidence(self.root)["checks"]["publicApiTransfersSucceeded"])

    def test_rejects_new_client_channel_for_backend_transfer(self):
        path = self.root / "client/channels.tsv"
        with path.open("a") as output: output.write("\n0\t4\tACTIVE\tTRANSFER\tlocal\tremote")
        self.assertFalse(inspect_evidence(self.root)["checks"]["threeClientChannelsFromActivation"])


if __name__ == "__main__":
    unittest.main()
