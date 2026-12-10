package com.trustvault.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.trustvault.config.VaultProperties;

/** Unit tests for the MAC chain building block (no database needed). */
class LedgerMacTest {

    private static VaultProperties props(String key) {
        return new VaultProperties(key, null, null, false, "UTC", 1, 5, 20, Duration.ofMinutes(15), 10, 90);
    }

    private static final String KEY = "dGVzdC1vbmx5LWxlZGdlci1rZXktdGhhdC1pcy1sb25nLWVub3VnaA==";

    @Test
    void canonicalFormIsUnambiguous() {
        // without length prefixes these two would both become "a|b|c"
        assertThat(LedgerMac.canonical(1, 2, "a|b", "c")).isNotEqualTo(LedgerMac.canonical(1, 2, "a", "b|c"));
        // null and the empty string must differ too
        assertThat(LedgerMac.canonical(1, 2, (String) null)).isNotEqualTo(LedgerMac.canonical(1, 2, ""));
    }

    @Test
    void sameInputSameMacAndAnyChangeChangesIt() {
        LedgerMac mac = new LedgerMac(props(KEY));
        String a = mac.sign(LedgerMac.canonical(5, 1000, "alice", "VIEW"));
        assertThat(mac.sign(LedgerMac.canonical(5, 1000, "alice", "VIEW"))).isEqualTo(a).hasSize(64);
        assertThat(mac.sign(LedgerMac.canonical(5, 1000, "alicf", "VIEW"))).isNotEqualTo(a);
        assertThat(mac.sign(LedgerMac.canonical(5, 1001, "alice", "VIEW"))).isNotEqualTo(a);
    }

    @Test
    void aDifferentKeyGivesADifferentMac() {
        String other = "YW5vdGhlci10ZXN0LWtleS10aGF0LWlzLWFsc28tbG9uZy1lbm91Z2g=";
        String canonical = LedgerMac.canonical(1, 1, "x");
        assertThat(new LedgerMac(props(KEY)).sign(canonical)).isNotEqualTo(new LedgerMac(props(other)).sign(canonical));
    }

    @Test
    void aMissingOrShortKeyStopsTheApplication() {
        assertThatThrownBy(() -> new LedgerMac(props(""))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new LedgerMac(props("c2hvcnQ="))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new LedgerMac(props("not base64 !!"))).isInstanceOf(IllegalStateException.class);
    }
}
