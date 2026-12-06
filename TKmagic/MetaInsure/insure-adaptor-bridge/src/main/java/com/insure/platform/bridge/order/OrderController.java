package com.insure.platform.bridge.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.insure.platform.bridge.terminal.OrderMapper;
import com.insure.platform.bridge.terminal.TerminalAdapter;
import com.insure.platform.common.ApiResponse;
import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/insure/orders")
public class OrderController {
    private final ObjectMapper json;
    private final OrderMapper mapper;
    private final InsureOrderService service;
    private final OrderRepository orders;

    public OrderController(ObjectMapper json, OrderMapper mapper, InsureOrderService service, OrderRepository orders) {
        this.json = json;
        this.mapper = mapper;
        this.service = service;
        this.orders = orders;
    }

    @PostMapping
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
    public ApiResponse<OrderView> get(@PathVariable String orderNo) {
        return ApiResponse.ok(orders.get(orderNo));
    }
}
