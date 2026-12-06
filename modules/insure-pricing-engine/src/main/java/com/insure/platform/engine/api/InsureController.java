package com.insure.platform.engine.api;

import com.insure.platform.common.model.InsureQuoteRequest;
import com.insure.platform.common.model.Terminal;
import com.insure.platform.common.web.ApiResponse;
import com.insure.platform.engine.flow.FormFlow;
import com.insure.platform.engine.flow.QuoteFlow;
import com.insure.platform.engine.flow.TerminalFormPresenter;
import com.insure.platform.engine.flow.TerminalFormPresenter.PresentedForm;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 表单获取与保费试算入口，通过 productCode 驱动配置引擎，无需区分标品与特品。 */
@RestController
@RequestMapping("/api/v1/insure")
@Tag(name = "投保表单与保费试算", description = "配置驱动动态表单裁剪、规则校验与动态算费")
public class InsureController {
    private final FormFlow forms;
    private final QuoteFlow quotes;
    private final ObjectProvider<TerminalFormPresenter> presenters;

    public InsureController(FormFlow forms, QuoteFlow quotes, ObjectProvider<TerminalFormPresenter> presenters) {
        this.forms = forms;
        this.quotes = quotes;
        this.presenters = presenters;
    }

    @GetMapping("/products/{productCode}/form")
    @Operation(summary = "按终端获取动态投保表单")
    public ApiResponse<PresentedForm> form(@PathVariable String productCode,
                                           @RequestParam(required = false) String terminal,
                                           @RequestHeader(name = "X-Terminal", required = false) String header) {
        var request = new InsureQuoteRequest(productCode, Terminal.resolve(header, terminal).name(),
                null, null, null, null, null, Map.of());
        var result = forms.execute(request);
        var presenter = presenters.getIfAvailable();
        return ApiResponse.ok(presenter == null ? PresentedForm.plain(result) : presenter.present(result));
    }

    @PostMapping("/quote")
    @Operation(summary = "执行规则校验、动态算费与特品优惠试算")
    public ApiResponse<QuoteFlow.Result> quote(@RequestBody InsureQuoteRequest request,
                                               @RequestHeader(name = "X-Terminal", required = false) String header) {
        String terminal = Terminal.resolve(header, request.terminal()).name();
        return ApiResponse.ok(quotes.execute(new InsureQuoteRequest(request.productCode(), terminal, request.insuredAge(),
                request.insuredGender(), request.coverageAmount(), request.hasSocialSecurity(), request.idCard(), request.extFields())));
    }
}
