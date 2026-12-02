package it.lumontech.ctd.common;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CredentialCipherTest {

    private static CredentialCipher cipher(String key) {
        return new CredentialCipher(new AppProperties("http://x",
                new AppProperties.Security("x".repeat(32), Duration.ofHours(1), "ctd", key), null, null, null, null, null));
    }

    @Test
    void roundTripAndRandomIv() {
        CredentialCipher c = cipher("chiave-di-prova-sufficiente");
        String a = c.encrypt("password-aruba");
        assertThat(a).startsWith("v1:").isNotEqualTo(c.encrypt("password-aruba"));
        assertThat(c.decrypt(a)).isEqualTo("password-aruba");
    }

    @Test
    void wrongKeyFails() {
        String enc = cipher("chiave-di-prova-sufficiente").encrypt("segreto");
        assertThatThrownBy(() -> cipher("altra-chiave-di-prova-xx").decrypt(enc)).isInstanceOf(BusinessException.class);
    }
}
