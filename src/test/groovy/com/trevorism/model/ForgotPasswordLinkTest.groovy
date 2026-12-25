package com.trevorism.model

import com.trevorism.service.ResetCode
import org.junit.jupiter.api.Test

class ForgotPasswordLinkTest {

    @Test
    void testToResetUrl() {
        ForgotPasswordLink forgotPasswordLink = new ForgotPasswordLink(id: "test")
        assert "https://login.auth.trevorism.com/reset/test~secret" == forgotPasswordLink.toResetUrl("secret")
    }

    @Test
    void testToResetUrlForTenant() {
        ForgotPasswordLink forgotPasswordLink = new ForgotPasswordLink(id: "test", tenantId: "t1")
        assert "https://login.auth.trevorism.com/reset/t1/test~secret" == forgotPasswordLink.toResetUrl("secret")
    }

    @Test
    void testResetUrlCarriesNoDotSoTheSinglePageAppLoadsIt() {
        String secret = ResetCode.generateSecret()

        [new ForgotPasswordLink(id: "42"), new ForgotPasswordLink(id: "42", tenantId: "t1")].each { link ->
            String url = link.toResetUrl(secret)
            assert !url.substring(url.lastIndexOf('/') + 1).contains(".")
        }
    }
}
