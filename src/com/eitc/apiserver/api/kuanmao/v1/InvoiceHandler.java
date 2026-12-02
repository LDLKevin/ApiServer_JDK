package com.eitc.apiserver.api.kuanmao.v1;

import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.api.kuanmao.Invoice;
import com.eitc.apiserver.api.kuanmao.InvoiceRepository;
import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * CRUD on 發票 at {@code /api/kuanmao/v1/invoice}. Same shape as
 * {@code kuanmao.v1.ContainerHandler}: GET (all, or {@code ?no=}), POST, PUT (replace
 * every field), DELETE {@code ?no=}.
 *
 * <p>Required: no, buyer, amount, tax, invoiceDate (yyyy-MM-dd), status. Optional: buyerId.
 */
public final class InvoiceHandler implements ApiHandler {

    private static final String[] FIELDS = {"no", "buyerId", "buyer", "amount", "tax", "invoiceDate", "status"};

    private final InvoiceRepository repository;

    public InvoiceHandler(InvoiceRepository repository) {
        this.repository = repository;
    }

    @Override
    public Set<String> methods() {
        return Set.of("GET", "POST", "PUT", "DELETE");
    }

    @Override
    public ApiResult<?> handle(ApiRequest request) throws SQLException {
        switch (request.method()) {
            case "GET":
                return get(request);
            case "POST":
                return post(request);
            case "PUT":
                return put(request);
            case "DELETE":
                return delete(request);
            default:
                throw new IllegalStateException("Unsupported method: " + request.method());
        }
    }

    private ApiResult<?> get(ApiRequest request) throws SQLException {
        if (request.optionalParam("no").isPresent()) {
            request.ensureOnlyParams("no");
            Optional<Invoice> found = repository.find(request.requireText("no"));
            return found.isPresent() ? ApiResult.success(found.get()) : ApiResult.error(404, "查無資料");
        }
        request.ensureOnlyParams();
        return ApiResult.success(repository.findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Invoice invoice = fromParams(request);
        repository.insert(invoice);
        return ApiResult.success("新增成功", repository.find(invoice.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Invoice invoice = fromParams(request);
        if (repository.update(invoice) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", repository.find(invoice.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("no");
        if (repository.delete(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Invoice fromParams(ApiRequest request) {
        request.ensureOnlyParams(FIELDS);
        return new Invoice(
                request.requireText("no"),
                request.optionalText("buyerId").orElse(null),
                request.requireText("buyer"),
                request.requireDecimal("amount"),
                request.requireDecimal("tax"),
                request.requireDate("invoiceDate"),
                request.requireText("status"),
                null,
                null);
    }
}
