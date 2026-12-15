package cn.jualn.miniapp.module.points.web.material;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.points.model.PointsProblems.invalid;
import static cn.jualn.miniapp.module.points.web.PointsRequestJson.*;

public final class PointFileRequests {
    private PointFileRequests() {}

    public record FileDeclaration(String fileName,String kind,String contentType,int sizeBytes) {}
    public record UploadRequest(List<FileDeclaration> files) {
        @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static UploadRequest parse(JsonNode root) {
            closed(root,Set.of("files"));var items=root.get("files");
            if(items==null || !items.isArray() || items.isEmpty() || items.size()>9) throw invalid("files");
            var files=new ArrayList<FileDeclaration>();
            for(var item:items) {
                closed(item,Set.of("fileName","kind","contentType","sizeBytes"));
                var kind=string(item.get("kind"),"kind",16);var type=string(item.get("contentType"),"contentType",128);
                boolean valid=switch(kind) {
                    case "IMAGE" -> Set.of("image/jpeg","image/png","image/webp").contains(type);
                    case "VIDEO" -> "video/mp4".equals(type);
                    case "PDF" -> "application/pdf".equals(type);
                    case "WORD" -> Set.of("application/msword","application/vnd.openxmlformats-officedocument.wordprocessingml.document").contains(type);
                    default -> false;
                };
                if(!valid) throw invalid("contentType");
                files.add(new FileDeclaration(string(item.get("fileName"),"fileName",255),kind,type,integer(item.get("sizeBytes"),"sizeBytes",1,10485760)));
            }
            return new UploadRequest(List.copyOf(files));
        }
    }
    public record RegisterRequest(String uploadId,int fileIndex) {
        @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static RegisterRequest parse(JsonNode root) {
            closed(root,Set.of("uploadId","fileIndex"));return new RegisterRequest(string(root.get("uploadId"),"uploadId",128),integer(root.get("fileIndex"),"fileIndex",0,8));
        }
    }
}
