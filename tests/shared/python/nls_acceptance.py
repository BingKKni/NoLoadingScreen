"""Shared log checks for real-client acceptance runners."""


def unexpected_nls_failures(log_text: str) -> list:
    markers = (
        "Could not adopt the outgoing world",
        "Could not build the placeholder world",
        "Could not install the placeholder world",
        "Placeholder world failed during rendering or local update",
        "Placeholder world is incomplete, dropping it",
        "falling back to upstream culling",
        "falling back to vanilla cape continuity",
        "MixinApplyError",
        "MixinTransformerError",
        "InvalidInjectionException",
    )
    return [line for line in log_text.splitlines() if any(marker in line for marker in markers)]
