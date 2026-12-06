package com.insure.platform.engine.rate;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** 将配置的闭区间映射为数据库因子键，依据整数输入匹配，避免截断年龄或职业类别。 */
record FactorBandSelector(String tableCode, String factorKey) {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");
    private record Band(int min, int max, String key) {}

    static FactorBandSelector select(Map<String, Object> table, InsureContext context) {
        if (table == null || !(table.get("bands") instanceof List<?> entries)
                || entries.isEmpty() || entries.size() > 128) {
            throw invalid("缺少有效的费率区间配置，请发布支持试算的产品版本");
        }
        String code = identifier(table.get("tableCode"), 64);
        String field = identifier(table.get("factorField"), 128);
        List<Band> bands = new ArrayList<>(entries.size());
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> band)) {
                throw invalid("费率区间必须是包含 min、max、key 的对象");
            }
            int min = configBoundary(band.get("min"));
            int max = configBoundary(band.get("max"));
            if (min > max) {
                throw invalid("费率区间下限不能大于上限");
            }
            bands.add(new Band(min, max, identifier(band.get("key"), 128)));
        }
        bands.sort(Comparator.comparingInt(Band::min));
        for (int i = 1; i < bands.size(); i++) {
            if (bands.get(i).min() <= bands.get(i - 1).max()) {
                throw invalid("费率区间存在重叠");
            }
        }
        int input;
        try {
            input = integer(context.getFieldValue(field));
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new BizException(ErrorCode.RATE_CALC_ERROR, "费率因子字段 " + field + " 需要有效整数");
        }
        return bands.stream().filter(band -> input >= band.min() && input <= band.max())
                .findFirst().map(band -> new FactorBandSelector(code, band.key()))
                .orElseThrow(() -> new BizException(ErrorCode.RATE_CALC_ERROR, "输入值未命中已配置的费率区间"));
    }

    private static String identifier(Object value, int length) {
        if (!(value instanceof String text) || text.length() > length || !IDENTIFIER.matcher(text).matches()) {
            throw invalid("费率表编码、因子字段或因子键不合法");
        }
        return text;
    }

    private static int configBoundary(Object value) {
        try {
            return integer(value);
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw invalid("费率区间端点必须是有效整数");
        }
    }

    private static int integer(Object value) {
        if (!(value instanceof Number || value instanceof String) || value.toString().length() > 64) {
            throw new IllegalArgumentException();
        }
        return new BigDecimal(value.toString()).intValueExact();
    }

    private static BizException invalid(String message) {
        return new BizException(ErrorCode.ENGINE_CONFIG_ERROR, message);
    }
}
