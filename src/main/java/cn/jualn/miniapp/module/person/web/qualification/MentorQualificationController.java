package cn.jualn.miniapp.module.person.web.qualification;

import cn.jualn.miniapp.module.person.model.PersonnelQueryModels;


import cn.jualn.miniapp.module.person.web.PersonnelPageResponse;
import cn.jualn.miniapp.module.person.web.PersonnelAuditResponse;


import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.module.person.bo.MentorWorkflowBO;
import cn.jualn.miniapp.module.person.bo.PersonnelAccountBO;
import cn.jualn.miniapp.module.person.model.qualification.MentorQualification.ProfileWrite;
import cn.jualn.miniapp.module.person.model.qualification.MentorQualification.QualificationChange;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.binding.ManagedPersonBindingService;
import cn.jualn.miniapp.module.person.service.qualification.MentorManagementService;
import cn.jualn.miniapp.module.person.service.qualification.MentorWorkflowService;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import static cn.jualn.miniapp.module.person.web.PersonHttp.ok;
import static cn.jualn.miniapp.module.person.web.PersonHttp.resource;
import static cn.jualn.miniapp.module.person.web.PersonnelRequestBody.body;

@RestController
@RequiredArgsConstructor
public class MentorQualificationController {
    private final MentorManagementService mentors;
    private final MentorWorkflowService mentorWorkflow;
    private final ManagedPersonBindingService mentorBindings;
    private final PersonAuthentication authentication;
    private final UserAccountService users;

    private long admin() {
        return authentication.actor();
    }

    private long mini() {
        StpUtil.checkLogin();
        long user = StpUtil.getLoginIdAsLong();
        users.assertLoginAllowed(user);
        return user;
    }

    private static long user(String s) {
        return PersonAuthentication.userId(s);
    }

    @GetMapping("/v1/admin/mentor-candidates")
    public ResponseEntity<PersonnelQueryModels.Page<MentorWorkflowBO.Candidate>> mentorCandidates(@RequestParam String q, @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return ok(mentorWorkflow.candidates(admin(),q,page,pageSize));
    }

    @PostMapping("/v1/admin/mentors")
    public ResponseEntity<MentorResponses.Mentor> createMentor(@RequestBody byte[] input,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        return resource(mentorWorkflow.create(admin(),body(input,MentorWorkflowBO.Create.class),key),MentorResponseMapper::mentor);
    }

    @GetMapping("/v1/admin/mentors/{personId}/account-options")
    public ResponseEntity<PersonnelQueryModels.Page<PersonnelAccountBO.AccountOption>> mentorAccounts(@PathVariable String personId,@RequestParam String q,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize) {
        return ok(mentorWorkflow.accounts(admin(),personId,q,page,pageSize));
    }

    @GetMapping("/v1/admin/mentors/{personId}/account-binding")
    public ResponseEntity<PersonnelAccountBO.BindingView> mentorBinding(@PathVariable String personId) {
        var result=mentorBindings.getMentorBinding(admin(),personId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(result.etag()).body(result.value());
    }

    @PostMapping("/v1/admin/mentors/{personId}/account-binding")
    public ResponseEntity<PersonnelAccountBO.BindingView> changeMentorBinding(@PathVariable String personId,@RequestBody byte[] input,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@RequestHeader(value="If-Match",required=false) String match) {
        var result=mentorBindings.changeMentorBinding(admin(),personId,body(input,PersonnelAccountBO.BindingChange.class),key,match);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(result.etag()).body(result.value());
    }

    @GetMapping("/v1/admin/mentors")
    public ResponseEntity<PersonnelPageResponse<MentorResponses.Mentor>> mentors(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize, @RequestParam(required = false) String q, @RequestParam(required = false) String qualificationStatus, @RequestParam(required = false) String bindingState) {
        return ok(PersonnelPageResponse.from(mentors.list(admin(), page, pageSize, q, qualificationStatus, bindingState), MentorResponseMapper::mentor));
    }

    @GetMapping("/v1/admin/mentors/{personId}")
    public ResponseEntity<MentorResponses.Mentor> mentor(@PathVariable String personId) {
        return resource(mentors.get(admin(), personId), MentorResponseMapper::mentor);
    }

    @PutMapping("/v1/admin/mentors/{personId}")
    public ResponseEntity<MentorResponses.Mentor> put(@PathVariable String personId, @RequestBody byte[] input, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match, @RequestHeader(value = "If-None-Match", required = false) String none) {
        long actor = admin();
        return resource(mentors.put(actor, personId, body(input, ProfileWrite.class), key, match, none), MentorResponseMapper::mentor);
    }

    @PostMapping("/v1/admin/mentors/{personId}/qualification-changes")
    public ResponseEntity<MentorResponses.Mentor> qualification(@PathVariable String personId, @RequestBody byte[] input, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        long actor = admin();
        return resource(mentors.change(actor, personId, body(input, QualificationChange.class), key, match), MentorResponseMapper::mentor);
    }

    @GetMapping("/v1/admin/mentors/{personId}/history")
    public ResponseEntity<PersonnelPageResponse<PersonnelAuditResponse>> mentorHistory(@PathVariable String personId, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        return ok(PersonnelPageResponse.from(mentors.history(admin(), personId, page, pageSize), PersonnelAuditResponse::from));
    }

    @GetMapping("/v1/admin/mentors/{personId}/answers")
    public ResponseEntity<PersonnelPageResponse<MentorResponses.Answer>> answers(@PathVariable String personId, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize, @RequestParam(required = false) String authorUserId) {
        return ok(PersonnelPageResponse.from(mentors.answers(admin(), personId, page, pageSize, authorUserId==null?null:user(authorUserId)), MentorResponseMapper::answer));
    }

    @GetMapping("/v1/mentors/{userId}")
    public ResponseEntity<MentorResponses.CertifiedMentor> certified(@PathVariable String userId) {
        return ok(MentorResponseMapper.certified(mentors.certified(mini(), user(userId))));
    }
}
