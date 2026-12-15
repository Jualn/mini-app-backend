package cn.jualn.miniapp.module.points.web.application;

import cn.jualn.miniapp.module.points.model.application.ApplicationStatus;
import cn.jualn.miniapp.module.points.service.application.CorrectLedgerCommand;
import cn.jualn.miniapp.module.points.service.application.CreatePointApplication;
import cn.jualn.miniapp.module.points.service.application.ReviewPointApplication;

import cn.jualn.miniapp.module.points.service.application.PointsService;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import static cn.jualn.miniapp.module.points.model.PointsProblems.invalid;
import static cn.jualn.miniapp.module.points.web.PointsRequestJson.*;

/** Strict local parsing: legacy global coercions and open-property behavior do not apply here. */
public final class PointsRequests {
    private PointsRequests() {}
    public record Create(String title,String description,List<String> fileIds,String acceptingOrganizationId) {
        @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static Create parse(JsonNode root) {
            closed(root,Set.of("title","description","fileIds","acceptingOrganizationId"));
            var files=new ArrayList<String>();var items=root.get("fileIds");
            if(items==null || !items.isArray()) throw invalid("fileIds");
            for(var item:items) files.add(string(item,"fileIds",128));
            var body=new Create(string(root.get("title"),"title",120),string(root.get("description"),"description",10000),List.copyOf(files),string(root.get("acceptingOrganizationId"),"acceptingOrganizationId",128));
            PointsService.validate(body.command());return body;
        }
        public CreatePointApplication command() { return new CreatePointApplication(title,description,fileIds,acceptingOrganizationId); }
    }
    public record Close(String reason) {
        @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static Close parse(JsonNode root) {closed(root,Set.of("reason"));return new Close(string(root.get("reason"),"reason",2000));}
    }
    public record Review(ApplicationStatus decision,Integer awardedPoints,String reviewNote) {
        @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static Review parse(JsonNode root) {
            closed(root,Set.of("decision","awardedPoints","reviewNote"));
            ApplicationStatus decision;
            try { decision=ApplicationStatus.valueOf(string(root.get("decision"),"decision",16)); }
            catch(IllegalArgumentException invalidDecision) { throw invalid("decision"); }
            Integer points=root.has("awardedPoints")?integer(root.get("awardedPoints"),"awardedPoints",1,10):null;
            if(decision==ApplicationStatus.REJECTED && root.has("awardedPoints")) throw invalid("awardedPoints");
            var body=new Review(decision,points,root.has("reviewNote")?string(root.get("reviewNote"),"reviewNote",2000):null);
            PointsService.validate(body.command());return body;
        }
        public ReviewPointApplication command() { return new ReviewPointApplication(decision,awardedPoints,reviewNote); }
    }
    public record Reversal(String reason,String basis) {
        @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static Reversal parse(JsonNode root) {
            closed(root,Set.of("reason","basis"));return new Reversal(string(root.get("reason"),"reason",2000),string(root.get("basis"),"basis",2000));
        }
    }
    public record Correction(int correctedPoints,String reason,String basis) {
        @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static Correction parse(JsonNode root) {
            closed(root,Set.of("correctedPoints","reason","basis"));return new Correction(integer(root.get("correctedPoints"),"correctedPoints",1,10),string(root.get("reason"),"reason",2000),string(root.get("basis"),"basis",2000));
        }
        public CorrectLedgerCommand command() {return new CorrectLedgerCommand(correctedPoints,reason,basis);}
    }
}
