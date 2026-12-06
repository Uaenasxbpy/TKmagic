package com.insure.platform.engine.controller;

import java.util.Map;

import com.insure.platform.common.ApiResponse;
import com.insure.platform.common.InsureQuoteRequest;
import com.insure.platform.common.Terminal;
import com.insure.platform.engine.flow.FormFlow;
import com.insure.platform.engine.flow.QuoteFlow;
import com.insure.platform.engine.flow.TerminalFormPresenter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 两个入口用 productCode 选择当前配置，控制器无需区分标品和特品。 */
@RestController
@RequestMapping("/api/v1/insure")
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
    public ApiResponse<Object> form(@PathVariable String productCode, @RequestParam(required = false) String terminal,
                                    @RequestHeader(name = "X-Terminal", required = false) String header) {
        var request = new InsureQuoteRequest(productCode, Terminal.resolve(header, terminal).name(),
                null, null, null, null, null, Map.of());
        var result = forms.execute(request);
        var presenter = presenters.getIfAvailable();
        return ApiResponse.ok(presenter == null ? result : presenter.present(result));
    }

    @PostMapping("/quote")
    public ApiResponse<QuoteFlow.Result> quote(@RequestBody InsureQuoteRequest request,
            @RequestHeader(name = "X-Terminal", required = false) String header) {
        String terminal = Terminal.resolve(header, request.terminal()).name();
        return ApiResponse.ok(quotes.execute(new InsureQuoteRequest(request.productCode(), terminal, request.insuredAge(),
                request.insuredGender(), request.coverageAmount(), request.hasSocialSecurity(), request.idCard(), request.extFields())));
    }
}
