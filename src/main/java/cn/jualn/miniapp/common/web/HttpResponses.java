package cn.jualn.miniapp.common.web;

import java.net.URI;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

public final class HttpResponses {
    private HttpResponses() {
    }

    public static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    public static <T> ResponseEntity<T> noStore(ResponseEntity<T> response) {
        return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders())
                .cacheControl(CacheControl.noStore()).body(response.getBody());
    }

    public static <T> ResponseEntity<T> noContent() {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    public static <T> ResponseEntity<T> created(URI location, T body) {
        return ResponseEntity.created(location).cacheControl(CacheControl.noStore()).body(body);
    }
}
