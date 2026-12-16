package cn.jualn.miniapp.module.points.web.imports;

import cn.jualn.miniapp.module.points.service.imports.ServiceHoursImports;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

import static cn.jualn.miniapp.module.points.web.PointsHttp.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;

@RestController
@RequiredArgsConstructor
public class ServiceImportController {
    private static final String IMPORTS = ADMIN_POINTS + "/service-imports";
    private final ServiceHoursImports imports;
    private final ObjectMapper json;

    @GetMapping(IMPORTS + "/template")
    ResponseEntity<byte[]> template() {
        return workbook("service-hours-template.xlsx", imports.template(admin()));
    }

    @PostMapping(value = IMPORTS, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<JsonNode> preview(@RequestHeader(KEY) String key, @RequestPart MultipartFile file,
                              @RequestParam String format, @RequestParam String organizationId,
                              @RequestParam(required = false) String sessionId, HttpServletRequest request)
            throws IOException, jakarta.servlet.ServletException {
        if (file.isEmpty() || file.getSize() > 20L * 1024 * 1024) throw invalid("file");
        JsonNode period = null;
        var part = request.getPart("period");
        if (part != null) {
            if (part.getSize() > 2048) throw invalid("period");
            try (var input = part.getInputStream()) {
                period = json.readTree(input);
            } catch (JsonProcessingException failure) {
                throw invalid("period");
            }
        }
        var result = imports.preview(admin(), key, file.getBytes(), format, organizationId, period, sessionId);
        return created(IMPORTS + "/" + result.path("importId").asText(), result);
    }

    @GetMapping(IMPORTS + "/{importId}")
    ResponseEntity<java.util.Map<String,Object>> get(@PathVariable String importId) {
        return ok(imports.get(admin(), importId));
    }

    @GetMapping(IMPORTS + "/{importId}/rows")
    ResponseEntity<java.util.Map<String,Object>> rows(@PathVariable String importId, @RequestParam(defaultValue = "50") int limit,
                            @RequestParam(required = false) String cursor) {
        return ok(imports.rows(admin(), importId, limit, cursor));
    }

    @GetMapping(IMPORTS + "/{importId}/rows/{rowId}/person-options")
    ResponseEntity<java.util.Map<String,Object>> personOptions(@PathVariable String importId, @PathVariable String rowId,
                                    @RequestParam(required = false) String keyword,
                                    @RequestParam(defaultValue = "50") int limit,
                                    @RequestParam(required = false) String cursor,
                                    @RequestParam(required = false) String lookup,
                                    @RequestParam(required = false) String exactName,
                                    @RequestParam(required = false) String majorClass) {
        return ok(imports.personOptions(admin(), importId, rowId, keyword, limit, cursor, lookup, exactName, majorClass));
    }

    @PostMapping(IMPORTS + "/{importId}:resolve")
    ResponseEntity<JsonNode> resolve(@PathVariable String importId, @RequestHeader(KEY) String key,
                               @RequestBody JsonNode body) {
        return ok(imports.resolve(admin(), importId, key, body));
    }

    @PostMapping(IMPORTS + "/{importId}:commit")
    ResponseEntity<JsonNode> commit(@PathVariable String importId, @RequestHeader(KEY) String key,
                              @RequestBody JsonNode body) {
        return ok(imports.commit(admin(), importId, key, body));
    }
}
