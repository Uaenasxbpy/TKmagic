package com.insure.platform.order.terminal;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.Terminal;
import com.insure.platform.order.domain.InsureOrderBO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import java.math.BigDecimal;

/** 编译期生成四个映射方法，保留标准字段且拒绝同一个业务值出现两种不同口径。 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface OrderMapper {
    @Mapping(target = "userId", expression = "java(choose(dto.getUserId(), dto.getAccountUserId()))")
    InsureOrderBO app(OrderInputs.App dto, Terminal terminal);

    @Mapping(target = "insuredName", expression = "java(choose(dto.getInsuredName(), dto.getInsuredFullName()))")
    InsureOrderBO h5(OrderInputs.H5 dto, Terminal terminal);

    @Mapping(target = "coverageAmount", expression = "java(amount(dto.getCoverageAmount(), dto.getCoverageFen()))")
    InsureOrderBO mini(OrderInputs.Mini dto, Terminal terminal);

    @Mapping(target = "idCard", expression = "java(choose(dto.getIdCard(), dto.getInsuredDocumentNo()))")
    InsureOrderBO official(OrderInputs.Official dto, Terminal terminal);

    default String choose(String canonical, String alias) {
        if (canonical != null && alias != null && !canonical.equals(alias)) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "终端别名与标准字段的值冲突");
        }
        return canonical == null ? alias : canonical;
    }

    default BigDecimal amount(BigDecimal yuan, Long fen) {
        if (fen == null) return yuan;
        BigDecimal converted = BigDecimal.valueOf(fen, 2);
        if (yuan != null && yuan.compareTo(converted) != 0) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "coverageAmount 与 coverageFen 不一致");
        }
        return converted;
    }
}
