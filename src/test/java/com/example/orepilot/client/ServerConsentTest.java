package com.example.orepilot.client;

import static com.example.orepilot.config.ExecutionPolicy.*;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class ServerConsentTest {
    @Test
    public void allowHostOrSpecificPort() {
        assertTrue(ServerConsent.listed("MINE.LOCAL:25565", List.of("mine.local")));
        assertFalse(ServerConsent.listed("mine.local:25566", List.of("mine.local:25565")));
        assertFalse(ServerConsent.listed("mine.local.evil", List.of("mine.local")));
        assertFalse(ServerConsent.listed("", List.of("")));
    }

    @Test
    public void ipv6DoesNotTreatAddressTailAsPort() {
        assertTrue(ServerConsent.listed("[::1]:25565", List.of("[::1]")));
        assertFalse(ServerConsent.listed("2001:db8::1", List.of("2001:db8:")));
        assertTrue(ServerConsent.listed("2001:db8::1", List.of("2001:db8::1")));
    }

    @Test
    public void approvalIsScopedToTheExactConnectionAndEndpoint() {
        var consent = new ServerConsent();
        Object first = new Object(), second = new Object();
        String host = "local.test";
        consent.bind(first, host);
        assertFalse(consent.permitted(first, host, ASK_ON_JOIN, List.of()));
        assertTrue(consent.decide(first, host, false));
        assertFalse(consent.permitted(first, host, ANY_SERVER, List.of()));
        assertTrue(consent.decide(first, host, true));
        assertTrue(consent.permitted(first, host, ASK_ON_JOIN, List.of()));
        assertFalse(consent.permitted(first, host, ALLOWLIST, List.of()));
        assertTrue(consent.permitted(first, host, ALLOWLIST, List.of(host)));
        assertFalse(consent.permitted(second, host, ASK_ON_JOIN, List.of()));
        consent.bind(second, host);
        assertFalse(consent.decide(first, host, true));
        assertFalse(consent.permitted(second, host, ASK_ON_JOIN, List.of()));
        assertTrue(consent.decide(second, host, true));
        consent.bind(second, "other.test");
        assertFalse(consent.decide(second, host, true));
        assertFalse(consent.permitted(second, "other.test", ASK_ON_JOIN, List.of()));
        consent.reset();
        assertFalse(consent.decide(second, "other.test", true));
        assertFalse(consent.accepted());
    }

    @Test
    public void hiddenAddressStillRequiresConsentAndNeverMatchesAnAllowlist() {
        var consent = new ServerConsent();
        var remote = new Object();
        consent.bind(remote, "");
        assertFalse(consent.permitted(remote, "", ANY_SERVER, List.of()));
        assertTrue(consent.decide(remote, "", true));
        assertTrue(consent.permitted(remote, "", ASK_ON_JOIN, List.of()));
        assertFalse(consent.permitted(remote, "", ALLOWLIST, List.of("")));
        assertEquals(ASK_ON_JOIN, SINGLEPLAYER_ONLY.current());
    }
}
