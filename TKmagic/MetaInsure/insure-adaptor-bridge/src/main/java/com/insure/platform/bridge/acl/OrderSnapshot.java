package com.insure.platform.bridge.acl;

import com.insure.platform.bridge.order.InsureOrderBO;
import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.ProductMetaConfig;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

/** 一次固化下单字段及两套映射，异步出单时无需重新加载可能已变化的产品配置。 */
public record OrderSnapshot(Map<String, Object> fields, Map<String, String> underwriting, Map<String, String> policy) {
    public static OrderSnapshot capture(String no, InsureOrderBO input, BigDecimal premium, ProductMetaConfig config) {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (input.extFields() != null) {
            input.extFields().forEach((key, value) -> {
                fields.put(key, value);
                fields.put("extFields." + key, value);
            });
        }
        // 服务端字段最后覆盖，扩展参数不能改写订单号、核保号或已重算的保费。
        fields.put("orderNo", no);
        fields.put("productCode", input.productCode());
        fields.put("configVersion", config.version());
        fields.put("userId", input.userId());
        fields.put("terminal", input.terminal().name());
        fields.put("insuredName", input.insuredName());
        fields.put("insuredAge", input.insuredAge());
        fields.put("insuredGender", input.insuredGender());
        fields.put("idCard", input.idCard());
        fields.put("hasSocialSecurity", input.hasSocialSecurity());
        fields.put("coverageAmount", input.coverageAmount());
        fields.put("premium", premium);
        fields.put("underwriteNo", null);
        var mappings = config.downstreamMapping();
        var underwrite = rules(mappings, "underwriteSystem", "UNDERWRITING", fields);
        var policy = rules(mappings, "policySystem", "POLICY", fields);
        return new OrderSnapshot(fields, underwrite, policy);
    }

    private static Map<String, String> rules(Map<String, Map<String, String>> all, String system,
                                             String legacy, Map<String, Object> fields) {
        Map<String, String> rules = all == null ? null : all.getOrDefault(system, all.get(legacy));
        if (rules == null || rules.isEmpty()) {
            throw new BizException(ErrorCode.ENGINE_CONFIG_ERROR, "缺少下游映射 " + system);
        }
        var destinations = new HashSet<String>();
        for (var rule : rules.entrySet()) {
            String dest = rule.getValue();
            if (!fields.containsKey(rule.getKey()) || dest == null || dest.isBlank() || dest.length() > 128
                    || !destinations.add(dest)) {
                throw new BizException(ErrorCode.ENGINE_CONFIG_ERROR, system + " 含未知字段、空目标或重复目标");
            }
        }
        return Map.copyOf(rules);
    }

    public Map<String, Object> underwritePayload() {
        return project(underwriting, null);
    }

    public Map<String, Object> policyPayload(String underwriteNo) {
        return project(policy, underwriteNo);
    }

    private Map<String, Object> project(Map<String, String> mapping, String underwriteNo) {
        Map<String, Object> result = new LinkedHashMap<>();
        mapping.forEach((source, destination) -> result.put(destination,
                "underwriteNo".equals(source) ? underwriteNo : fields.get(source)));
        return result;
    }
}
