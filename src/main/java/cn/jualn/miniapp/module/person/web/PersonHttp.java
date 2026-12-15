package cn.jualn.miniapp.module.person.web;

import cn.jualn.miniapp.module.person.model.PersonnelQueryModels;


import cn.jualn.miniapp.module.person.bo.PersonBO;

import java.net.URI;
import java.util.function.Function;


import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

import static cn.jualn.miniapp.module.person.PersonProblems.invalid;

/** Page parsing and no-store Person resource responses. */
public final class PersonHttp {
    private PersonHttp() {}

    public static int page(String value) {
        try {
            if (!value.matches("[1-9][0-9]*")) throw invalid("page");
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw invalid("page");
        }
    }

    public static int size(String value) {
        int size = page(value);
        if (size > 100) throw invalid("pageSize");
        return size;
    }

    public static <T> ResponseEntity<T> ok(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }

    public static <T, R> ResponseEntity<R> resource(PersonBO.Result<T> result, Function<T, R> convert) {
        var response = ResponseEntity.status(result.status()).cacheControl(CacheControl.noStore()).eTag(result.etag());
        if (result.location() != null) response.header(HttpHeaders.LOCATION, result.location());
        return response.body(convert.apply(result.value()));
    }

    public static <T, R> ResponseEntity<R> resource(PersonnelQueryModels.Resource<T> r, Function<T, R> convert) {
        var b = ResponseEntity.status(r.status()).cacheControl(CacheControl.noStore()).eTag(r.etag());
        if (r.location() != null) b.location(URI.create(r.location()));
        return b.body(convert.apply(r.value()));
    }
}
