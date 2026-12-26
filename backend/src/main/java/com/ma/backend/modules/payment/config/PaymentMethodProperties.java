package com.ma.backend.modules.payment.config;

import com.ma.backend.modules.payment.enums.PaymentMethod;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.payment.methods")
public class PaymentMethodProperties {

    private Boolean bakongEnabled;
    private Boolean codEnabled;
    private String defaultMethod;

    public PaymentMethod resolvedDefaultMethodOverride() {
        if (!StringUtils.hasText(defaultMethod)) {
            return null;
        }
        return PaymentMethod.fromValue(defaultMethod);
    }
}
