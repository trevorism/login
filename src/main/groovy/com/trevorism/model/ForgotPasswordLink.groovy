package com.trevorism.model

import com.trevorism.service.ResetCode

import java.time.Instant
import java.time.temporal.ChronoUnit

class ForgotPasswordLink {

    static final String RESET_BASE_URL = "https://login.auth.trevorism.com/reset"

    String id
    String username
    String secretHash
    Date expireDate = Date.from(Instant.now().plus(1, ChronoUnit.HOURS))
    String tenantId

    String toResetUrl(String secret) {
        String code = "${id}${ResetCode.SEPARATOR}${secret}"
        if (tenantId == null) {
            return "${RESET_BASE_URL}/${code}"
        }
        return "${RESET_BASE_URL}/${tenantId}/${code}"
    }
}
