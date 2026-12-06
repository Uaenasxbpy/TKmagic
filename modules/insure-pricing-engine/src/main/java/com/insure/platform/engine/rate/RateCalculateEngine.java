package com.insure.platform.engine.rate;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.model.ProductMetaConfig.RateConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Optional;

/** 按配置匹配因子并试算，完整得到金额后才写入上下文供折扣钩子使用。 */
@Service
public class RateCalculateEngine {
    private static final Logger log = LoggerFactory.getLogger(RateCalculateEngine.class);
    private final RateFactorRepository factors;
    private final PremiumFormula formulas = new PremiumFormula();

    public RateCalculateEngine(RateFactorRepository factors) {
        this.factors = factors;
    }

    public void calculate(InsureContext context) {
        try {
            RateConfig config = context.config().rateConfig();
            if (config == null) {
                throw new BizException(ErrorCode.ENGINE_CONFIG_ERROR, "产品尚未配置费率");
            }
            FactorBandSelector key = FactorBandSelector.select(config.baseFactorTable(), context);
            Optional<BigDecimal> found = factors.find(key.tableCode(), key.factorKey());
            boolean degraded = found.isEmpty();
            // 仅当正确的表和区间缺行时尝试显式默认费率。数据库故障或公式出错不使用默认值。
            BigDecimal base = found.orElse(config.defaultRate());
            if (!validRate(base)) {
                throw new BizException(ErrorCode.RATE_CALC_ERROR,
                        degraded ? "未找到费率因子，且缺少有效的正默认费率" : "数据库费率因子无效");
            }
            BigDecimal premium = formulas.evaluate(config.formula(), context, base);
            if (degraded) {
                log.warn("[RATE_CALC_ERROR] traceId={} productCode={} tableCode={} factorKey={} 已采用默认费率",
                        MDC.get("traceId"), context.config().productCode(), key.tableCode(), key.factorKey());
            }
            context.setBaseRate(base);
            context.setRawPremium(premium);
            context.setFinalPremium(premium);
            context.setRateDegraded(degraded);
        } catch (BizException e) {
            warn(context, e.getMessage());
            throw e;
        } catch (DataAccessException e) {
            warn(context, e.getClass().getSimpleName());
            throw new BizException(ErrorCode.RATE_CALC_ERROR, "费率因子数据库查询失败");
        } catch (RuntimeException e) {
            warn(context, e.getClass().getSimpleName());
            throw new BizException(ErrorCode.RATE_CALC_ERROR, "费率公式无法完成计算，请检查运算和参数");
        }
    }

    private static boolean validRate(BigDecimal rate) {
        if (rate == null || rate.signum() <= 0 || rate.precision() > 38) {
            return false;
        }
        BigDecimal normalized = rate.stripTrailingZeros();
        return normalized.scale() <= 6 && (long) normalized.precision() - normalized.scale() <= 6;
    }

    private static void warn(InsureContext context, String reason) {
        log.warn("[RATE_CALC_ERROR] traceId={} productCode={} reason={}",
                MDC.get("traceId"), context.config().productCode(), reason);
    }
}
