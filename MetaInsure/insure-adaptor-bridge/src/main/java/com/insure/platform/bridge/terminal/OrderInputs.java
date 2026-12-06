package com.insure.platform.bridge.terminal;

import java.math.BigDecimal;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

/** 对外保留统一字段，同时接收各端已有的别名。不同端的特有字段只由对应 DTO 解析。 */
public final class OrderInputs {
    private OrderInputs() {}

    @Getter @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Base {
        @JsonAlias("product_code") private String productCode;
        @JsonAlias("user_id") private String userId;
        @JsonAlias("insured_name") private String insuredName;
        @JsonAlias("id_card") private String idCard;
        @JsonAlias("insured_age") private Integer insuredAge;
        @JsonAlias("insured_gender") private String insuredGender;
        @JsonAlias("coverage_amount") private BigDecimal coverageAmount;
        @JsonAlias("has_social_security") private Boolean hasSocialSecurity;
        @JsonAlias("ext_fields") private Map<String, Object> extFields;
    }

    @Getter @Setter public static class App extends Base { private String accountUserId; }
    @Getter @Setter public static class H5 extends Base { private String insuredFullName; }
    @Getter @Setter public static class Mini extends Base { private Long coverageFen; }
    @Getter @Setter public static class Official extends Base { private String insuredDocumentNo; }
}
