package com.example.orepilot.config;

public enum ExecutionPolicy {
    ASK_ON_JOIN,
    // Preserve the two old TOML spellings. Both now require session consent.
    SINGLEPLAYER_ONLY,
    ALLOWLIST,
    ANY_SERVER;

    public ExecutionPolicy current() {
        return this == ALLOWLIST ? ALLOWLIST : ASK_ON_JOIN;
    }
}
