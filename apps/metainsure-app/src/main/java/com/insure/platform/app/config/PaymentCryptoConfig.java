package com.insure.platform.app.config;

import com.insure.platform.common.crypto.ChannelSignatureService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

import java.security.GeneralSecurityException;

/** 商户侧签名配置：仅加载商户私钥、银行公钥及京东密钥，不接触任何渠道私钥。 */
@Configuration
@PropertySource("classpath:payment-merchant-keys.properties")
public class PaymentCryptoConfig {

    @Bean
    public ChannelSignatureService channelSignatureService(
            @Value("${payment.merchant-private}") String merchantPrivate,
            @Value("${payment.bank-public}") String bankPublic,
            @Value("${payment.jd-key}") String jdKey) throws GeneralSecurityException {
        return ChannelSignatureService.forMerchant(merchantPrivate, bankPublic, jdKey);
    }
}
