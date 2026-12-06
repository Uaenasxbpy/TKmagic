package com.insure.platform.engine.rate;

import com.googlecode.aviator.AviatorEvaluator;
import com.googlecode.aviator.AviatorEvaluatorInstance;
import com.googlecode.aviator.Expression;
import com.googlecode.aviator.Options;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 只把金额、数字和布尔量带入独立沙箱；配置中的公式可以使用算术、比较、逻辑和三元运算。 */
final class PremiumFormula {
    private static final Set<String> VARIABLES = Set.of(
            "baseRate", "insuredAge", "coverageAmount", "hasSocialSecurity", "occupationClass", "familyCount");
    private static final Pattern TOKEN = Pattern.compile(
            "\\s*([a-zA-Z_][a-zA-Z_0-9]*|[0-9]+(?:\\.[0-9]+)?|&&|\\|\\||==|!=|<=|>=|[+*/()?:!<>-])");
    private static final int CACHE_LIMIT = 256;
    private final AviatorEvaluatorInstance aviator = AviatorEvaluator.newInstance();

    PremiumFormula() {
        aviator.enableSandboxMode();
        aviator.removeModule("io");
        aviator.setOption(Options.FEATURE_SET, Set.of());
        aviator.setOption(Options.ENABLE_PROPERTY_SYNTAX_SUGAR, false);
        aviator.setOption(Options.ALWAYS_PARSE_FLOATING_POINT_NUMBER_INTO_DECIMAL, true);
        aviator.setOption(Options.ALWAYS_PARSE_INTEGRAL_NUMBER_INTO_DECIMAL, true);
        aviator.setOption(Options.MATH_CONTEXT, MathContext.DECIMAL128);
        aviator.useLRUExpressionCache(CACHE_LIMIT);
    }

    BigDecimal evaluate(String formula, InsureContext context, BigDecimal baseRate) {
        Expression expression = compile(allowedFormula(formula));
        Map<String, Object> env = new HashMap<>();
        for (String name : expression.getVariableNames()) {
            if (name.equals("baseRate")) {
                env.put(name, baseRate);
            } else if (name.equals("hasSocialSecurity")) {
                if (!(context.getFieldValue(name) instanceof Boolean value)) {
                    throw failure("公式变量 hasSocialSecurity 需要布尔值");
                }
                env.put(name, value);
            } else {
                env.put(name, decimal(context.getFieldValue(name), name));
            }
        }
        Object result = expression.execute(env);
        if (!(result instanceof Number)) {
            throw failure("费率公式必须返回金额");
        }
        BigDecimal amount = decimal(result, "premium");
        if (amount.signum() < 0) {
            throw failure("费率公式不能产生负保费");
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private Expression compile(String formula) {
        Expression cached = aviator.getCachedExpression(formula);
        if (cached != null) {
            return cached;
        }
        synchronized (aviator) {
            // 批次轮换使旧版公式对应的字节码类加载器也可以被回收。
            if (aviator.getExpressionCacheSize() >= CACHE_LIMIT) {
                aviator.clearExpressionCache();
            }
            return aviator.compile(formula, true);
        }
    }

    private static String allowedFormula(String formula) {
        if (formula == null || formula.isBlank() || formula.length() > 512) {
            throw failure("费率公式不能为空或超过 512 个字符");
        }
        String input = formula.strip();
        Matcher matcher = TOKEN.matcher(input);
        StringJoiner tokens = new StringJoiner(" ");
        int index = 0;
        int count = 0;
        int depth = 0;
        boolean needsValue = true;
        // 连续扫描所有字符，再以空格分隔合法词元。操作数后不能调用函数或访问属性。
        while (index < input.length()) {
            if (++count > 96 || !matcher.region(index, input.length()).lookingAt()) {
                throw invalidSyntax();
            }
            String token = matcher.group(1);
            index = matcher.end();
            char first = token.charAt(0);
            if (Character.isLetter(first) || first == '_' || Character.isDigit(first)) {
                if (!needsValue || (!Character.isDigit(first) && !VARIABLES.contains(token)
                        && !token.equals("true") && !token.equals("false"))) {
                    throw invalidSyntax();
                }
                if (Character.isDigit(first)) {
                    token = decimal(new BigDecimal(token), "literal").toPlainString();
                }
                needsValue = false;
            } else if (token.equals("(")) {
                if (!needsValue || ++depth > 16) {
                    throw invalidSyntax();
                }
            } else if (token.equals(")")) {
                if (needsValue || --depth < 0) {
                    throw invalidSyntax();
                }
            } else if (needsValue) {
                if (!(token.equals("-") || token.equals("!"))) {
                    throw invalidSyntax();
                }
            } else {
                if (token.equals("!")) {
                    throw invalidSyntax();
                }
                needsValue = true;
            }
            tokens.add(token);
        }
        if (needsValue || depth != 0) {
            throw invalidSyntax();
        }
        return tokens.toString();
    }

    private static BigDecimal decimal(Object input, String name) {
        if (!(input instanceof Number || input instanceof String) || input.toString().length() > 80) {
            throw failure("金额或数值变量无效：" + name);
        }
        try {
            BigDecimal value = input instanceof BigDecimal dec ? dec : new BigDecimal(input.toString());
            if (value.precision() <= 38 && value.scale() >= -38 && value.scale() <= 38) {
                return value;
            }
        } catch (NumberFormatException ignored) {
            // 统一把不合法数值转换为可观测的业务错误。
        }
        throw failure("金额或数值变量超出范围：" + name);
    }

    private static BizException invalidSyntax() {
        return failure("费率公式含不支持的语法、变量或函数");
    }

    private static BizException failure(String detail) {
        return new BizException(ErrorCode.RATE_CALC_ERROR, detail);
    }
}
