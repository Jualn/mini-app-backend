package cn.jualn.miniapp.module.post.web.growth;

import cn.jualn.miniapp.module.media.api.growth.GrowthMedia;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.api.GrowthQualification;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordService;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor
public class GrowthRecordController {
    private final GrowthRecordService records;
    @GetMapping("/v1/users/me/growth-publishing-context") public ResponseEntity<GrowthQualification.Context> context(){return response(records.context());}
    @GetMapping("/v1/users/me/growth-records") public ResponseEntity<GrowthRecordService.Page> mine(@RequestParam(required=false) String recordType,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int pageSize){return response(records.page(true,null,null,recordType,cursor,pageSize));}
    @GetMapping("/v1/growth-records") public ResponseEntity<GrowthRecordService.Page> list(@RequestParam(required=false) String organizationId,@RequestParam(required=false) String personId,@RequestParam(required=false) String recordType,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int pageSize){return response(records.page(false,personId,organizationId,recordType,cursor,pageSize));}
    @GetMapping("/v1/growth-records/{postId}") public ResponseEntity<GrowthRecord.Record> get(@PathVariable long postId){return response(records.get(postId));}
    @PostMapping("/v1/growth-records") public ResponseEntity<GrowthRecord.Record> create(@RequestBody GrowthRecordRequest.Create request,@RequestHeader(value="Idempotency-Key",required=false) String key){
        var result=records.create(new GrowthRecord.Create(request.organizationId(),request.recordType(),request.title(),request.content(),request.mediaIds(),request.categoryId(),request.topicIds()),key);
        return ResponseEntity.created(URI.create("/v1/growth-records/"+result.link().postId())).cacheControl(CacheControl.noStore()).varyBy("Authorization").body(result);
    }
    @PostMapping("/v1/growth-media/uploads") public ResponseEntity<GrowthMedia.Upload> upload(@RequestBody GrowthRecordRequest.Upload request){return created(records.upload(new GrowthMedia.UploadCommand(request.organizationId(),request.recordType(),request.files(),request.postId())));}
    @PostMapping("/v1/growth-media") public ResponseEntity<GrowthMedia.File> register(@RequestBody GrowthRecordRequest.Register request){if(request.fileIndex()==null)throw PostProblems.invalid("fileIndex","REQUIRED","fileIndex required");return created(records.register(request.uploadId(),request.fileIndex()));}
    private <T> ResponseEntity<T> created(T result){return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).varyBy("Authorization").body(result);}
    private <T> ResponseEntity<T> response(T result){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).varyBy("Authorization").body(result);}
}
