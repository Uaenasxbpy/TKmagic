package com.insure.platform.engine.validate;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

@Component
public class IdCardFormatValidator implements FieldRuleValidator {
    private static final Pattern FORMAT = Pattern.compile("[1-9][0-9]{16}[0-9Xx]");
    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final String CHECK_DIGITS = "10X98765432";

    @Override public String ruleType() { return "ID_CARD_FORMAT"; }

    @Override
    public void validate(String fieldKey, Object value, Map<String, Object> params, String errorMsg) {
        if (!(value instanceof String id) || !FORMAT.matcher(id).matches()) {
            throw rejected(fieldKey, errorMsg);
        }
        try {
            LocalDate birthday = LocalDate.parse(id.substring(6, 14), DateTimeFormatter.BASIC_ISO_DATE);
            if (birthday.getYear() < 1 || birthday.isAfter(LocalDate.now())) {
                throw rejected(fieldKey, errorMsg);
            }
        } catch (DateTimeException e) {
            throw rejected(fieldKey, errorMsg);
        }
        // GB 11643 的 MOD 11-2 校验字符由前 17 位推导，身份证号码本身不写入日志。
        int sum = 0;
        for (int i = 0; i < WEIGHTS.length; i++) {
            sum += (id.charAt(i) - '0') * WEIGHTS[i];
        }
        if (Character.toUpperCase(id.charAt(17)) != CHECK_DIGITS.charAt(sum % 11)) {
            throw rejected(fieldKey, errorMsg);
        }
    }
}
