package com.insure.platform.order.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.web.ApiResponse;
import com.insure.platform.order.application.InsureOrderService;
import com.insure.platform.order.terminal.OrderMapper;
import com.insure.platform.order.terminal.TerminalAdapter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/insure/orders")
@Tag(name = "投保单管理", description = "四端参数归一建单、核保及订单进度查询")
public class OrderController {
    private final ObjectMapper json;
    private final OrderMapper mapper;
    private final InsureOrderService service;

    public OrderController(ObjectMapper json, OrderMapper mapper, InsureOrderService service) {
        this.json = json;
        this.mapper = mapper;
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "提交投保单并同步发起核保")
    public ApiResponse<OrderView> submit(@RequestHeader(name = "X-Terminal", required = false) String header,
                                         @RequestBody ObjectNode body) {
        var param = body.get("terminal");
        if (param != null && !param.isNull() && !param.isTextual()) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "terminal 必须为字符串");
        }
        var adapter = TerminalAdapter.resolve(header, param == null ? null : param.textValue());
        return ApiResponse.ok(service.submit(adapter.read(json, body, mapper)));
    }

    @GetMapping("/{orderNo}")
    @Operation(summary = "按投保单号查询核保、支付与承保状态")
    public ApiResponse<OrderView> get(@PathVariable String orderNo) {
        return ApiResponse.ok(service.getOrder(orderNo));
    }
}
