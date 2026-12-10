"""Independent evidence checks for the real proxy run (no packet simulation)."""
from collections import Counter
import re

MOVEMENT = {"Pos", "PosRot", "Rot", "StatusOnly"}


def inspect_evidence(run_dir):
    def text(relative):
        path = run_dir / relative
        return path.read_text(encoding="utf-8", errors="replace") if path.exists() else ""

    proxy = text("proxy/stdout.log")
    connected = re.findall(r"\[proxy-acceptance\] CONNECTED NlsAcceptance ([ab]) event=\d+", proxy)
    transfers = re.findall(r"\[proxy-acceptance\] TRANSFER_RESULT ([ab]) (\w+)", proxy)
    movement, early = Counter(), []
    packet_channels = set()
    for line in text("client/packets.tsv").splitlines():
        fields = line.split("\t")
        if len(fields) != 6: continue
        packet_channels.add(fields[1])
        if fields[3] in MOVEMENT:
            movement[fields[3]] += 1
            if fields[4] == "true": early.append(line)
    channel_events = [line.split("\t") for line in text("client/channels.tsv").splitlines()]
    active = [row for row in channel_events if len(row) == 6 and row[2] == "ACTIVE"]
    closed = [row for row in channel_events if len(row) == 6 and row[2] == "CLOSED"]
    transitions = text("client/transfers.tsv")
    completions = [line for line in transitions.splitlines() if "TRANSFER_COMPLETE" in line]
    identities = {name: re.findall(r"IDENTITY NlsAcceptance -> OK " + name + r" ([^\r\n]+)",
                                 text(f"backend-{name}/stdout.log")) for name in ("a", "b")}
    screenshots = [p.name for p in (run_dir / "client/screenshots").glob("*.png") if p.stat().st_size > 100]
    expected_shots = {"PROXY_TO_B_ON.png", "PROXY_TO_A_ON.png", "PROXY_TO_B_OFF.png", "PROXY_TO_A_OFF.png"}
    checks = {
        "proxyConnectedSequence": connected == ["a", "b", "a", "b", "a", "a"],
        "publicApiTransfersSucceeded": transfers == [("b", "SUCCESS"), ("a", "SUCCESS"), ("b", "SUCCESS"), ("a", "SUCCESS")],
        "backendControllersReportedBothIdentities": all(identities.values()),
        "clientConfirmedFourTransfers": len(completions) == 4,
        "behaviorAssertionsPassed": text("client/assertions.txt").startswith("PASS\n") and not text("client/failures.tsv"),
        "threeClientChannelsFromActivation": len(active) == 3 and len(packet_channels) == 3,
        "kickedAndCancelledChannelsClosed": len(closed) >= 2,
        "noMovementSubtypeDuringPlaceholder": not early,
        "realMovementObserved": bool(movement),
        "transitionScreenshots": expected_shots.issubset(screenshots),
    }
    return {"checks": checks, "passed": all(checks.values()), "connectedBackends": connected,
            "transferResults": transfers, "backendIdentities": identities, "clientTransferCompletions": completions,
            "channelEvents": channel_events, "movementSubtypes": dict(movement), "earlyMovement": early,
            "screenshots": screenshots}
