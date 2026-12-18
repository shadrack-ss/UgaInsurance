package ug.ugainsurance.shared.logging;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MaskingMessageConverterTests {

    @Test
    void phoneNumbersKeepOnlyTheirLastThreeDigits() {
        assertThat(MaskingMessageConverter.mask("OTP sent to +256772123456"))
                .isEqualTo("OTP sent to [phone ***456]");
        assertThat(MaskingMessageConverter.mask("payer 0701 234 567 approved"))
                .isEqualTo("payer [phone ***567] approved");
        assertThat(MaskingMessageConverter.mask("call 256-782-000-111"))
                .isEqualTo("call [phone ***111]");
    }

    @Test
    void nationalIdNumbersAreReplaced() {
        assertThat(MaskingMessageConverter.mask("NIN CM90012345ABCD checked"))
                .isEqualTo("NIN [id] checked");
    }

    @Test
    void otherNumbersAreLeftAlone() {
        assertThat(MaskingMessageConverter.mask("claim clm_41K9TZ amount 1500000 on 2026-11-02"))
                .isEqualTo("claim clm_41K9TZ amount 1500000 on 2026-11-02");
    }
}
