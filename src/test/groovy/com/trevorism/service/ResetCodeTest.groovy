package com.trevorism.service

import org.junit.jupiter.api.Test

class ResetCodeTest {

    @Test
    void testGeneratedSecretsAreUnguessable() {
        String first = ResetCode.generateSecret()
        String second = ResetCode.generateSecret()

        assert first != second
        assert first.length() >= 43
        assert !first.contains(ResetCode.SEPARATOR)
    }

    @Test
    void testRoundTripMatchesItsHash() {
        String secret = ResetCode.generateSecret()
        String storedHash = ResetCode.hash(secret)

        ResetCode parsed = ResetCode.parse("4879058768756736${ResetCode.SEPARATOR}${secret}")

        assert parsed.id == "4879058768756736"
        assert parsed.matches(storedHash)
    }

    @Test
    void testWrongSecretIsRefused() {
        ResetCode parsed = ResetCode.parse("4879058768756736${ResetCode.SEPARATOR}${ResetCode.generateSecret()}")

        assert !parsed.matches(ResetCode.hash(ResetCode.generateSecret()))
    }

    @Test
    void testLinkIdAloneIsNotACode() {
        assert ResetCode.parse("4879058768756736") == null
        assert !ResetCode.parse("4879058768756736${ResetCode.SEPARATOR}x").matches(null)
    }

    @Test
    void testMalformedCodesAreRejected() {
        assert ResetCode.parse(null) == null
        assert ResetCode.parse("") == null
        assert ResetCode.parse(ResetCode.SEPARATOR) == null
        assert ResetCode.parse("${ResetCode.SEPARATOR}secret") == null
        assert ResetCode.parse("4879058768756736${ResetCode.SEPARATOR}") == null
        assert ResetCode.parse("notanid${ResetCode.SEPARATOR}secret") == null
    }

}
