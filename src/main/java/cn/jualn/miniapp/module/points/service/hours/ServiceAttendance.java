package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.api.ServiceAttendancePolicy;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Site;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Session;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;

import static cn.jualn.miniapp.module.points.model.PointsCalendar.*;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsPage.page;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.*;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;

/** Onsite access is a session grant only. Never exposes registration answers or recognition commands. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ServiceAttendance {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ServiceHoursMapper store;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ServiceHoursService hours;

    public static List<String> eligibleHelpers(PersonBusinessScopes people,String organization,
                                               List<String> candidates,LocalDateTime now) {
        var selected=new ArrayList<String>();
        for(int at=0;at<candidates.size();at+=100) {
            var batch=candidates.subList(at,Math.min(at+100,candidates.size()));
            var current=people.verifiedCurrentMembers(organization,batch,now);
            var bindings=people.deliveryBindings(batch);
            for(var person:batch) {
                var binding=bindings.get(person);
                if(current.contains(person) && binding!=null && binding.userId()!=null &&
                        "ACTIVE".equals(binding.status())) selected.add(person);
            }
        }
        return selected;
    }

    static void addSummaries(ServiceHoursMapper store,String organization,List<Map<String,Object>> items,
                             List<String> ids,LocalDateTime now) {
        if(ids.isEmpty()) return;
        var facts=new HashMap<String,ServiceHoursMapper.AttendanceSummary>();
        for(var row:store.attendanceSummaries(organization,ids,now)) facts.put(row.sessionId(),row);
        for(var item:items) {
            var fact=facts.get(item.get("sessionId"));
            if(fact==null || !item.containsKey("recognitionStatus")) continue;
            boolean open=!"NOT_ENDED".equals(item.get("recognitionStatus"));
            boolean checked=!"MANUAL".equals(fact.method());
            boolean out=ServiceAttendancePolicy.checksOut(fact.method());
            item.put("attendanceSummary",wire("participantCount",java.math.BigInteger.valueOf(fact.participantCount()),
                    "pendingRecognitionCount",java.math.BigInteger.valueOf(open?fact.pendingRecognitionCount():0),
                    "effectiveCount",java.math.BigInteger.valueOf(fact.effectiveCount()),
                    "absentCount",java.math.BigInteger.valueOf(fact.absentCount()),
                    "revokedCount",java.math.BigInteger.valueOf(fact.revokedCount()),
                    "checkedInCount",checked?java.math.BigInteger.valueOf(fact.checkedInCount()):null,
                    "checkedOutCount",out?java.math.BigInteger.valueOf(fact.checkedOutCount()):null,
                    "attendanceIssueCount",checked?java.math.BigInteger.valueOf(open?fact.attendanceIssueCount():0):null));
        }
    }

    /** A source grants access only to its own category and only through its own current duty. */
    private enum Source {
        ACTIVITY("VOLUNTEERING","VOLUNTEER_SCHEDULE"), DUTY("DUTY_SERVICE","DUTY_PLAN");
        final String category;
        final String roster;
        Source(String category,String roster) { this.category=category; this.roster=roster; }
    }

    private record Access(String person,List<ServiceHoursMapper.AttendanceScope> scopes,Set<String> memberships,
                          java.time.LocalDate day) {
        List<Site> sites(ServiceHoursMapper store,String session,int offset,int limit) {
            return store.attendanceSites(person,scopes,memberships,day.minusDays(7),day.plusDays(90),session,offset,limit);
        }
    }

    private static Access access(long actor,ServiceHoursMapper store,ServiceHoursAuthorization authorization,
                                 PersonBusinessScopes people) {
        var decision=authorization.decision(actor);
        var scopes=new ArrayList<ServiceHoursMapper.AttendanceScope>();
        for (var source:Source.values()) {
            var duty=ServiceHoursAuthorization.coordinator(source.category);
            var scope=authorization.availableScope(decision,duty);
            scopes.add(new ServiceHoursMapper.AttendanceScope(source.category,source.roster,
                    scope.platform()?null:new TreeSet<>(scope.organizations())));
        }
        var person=people.trustedActivePersons(List.of(actor)).get(actor);
        var memberships=new TreeSet<String>();
        if(person!=null && scopes.stream().anyMatch(scope->scope.organizations()!=null)) {
            var facts=people.positiveOrganizationFacts(List.of(person),people.now());
            for(var fact:facts.getOrDefault(person,List.of())) memberships.add(fact.organizationId());
        }
        return new Access(person,scopes,memberships,shanghaiDate(store.now()));
    }

    public Map<String,Object> sites(long actor,int limit,String cursor) {
        people.lock(false);
        var access=access(actor,store,authorization,people);
        var page=page("attendance-sites",actor,limit,cursor,access);
        return page.result(access.sites(store,null,page.offset(),page.fetch()).stream().map(ServiceAttendance::site).toList());
    }

    public Map<String,Object> detail(long actor,String session,int limit,String cursor) {
        people.lock(false);
        var site = require(actor,session);
        var page = page("attendance-roster",actor,limit,cursor,session,site.organizationId());
        var rows = page.fromWindow(store.attendanceRoster(session,page.offset(),page.fetch()));
        var result = site(site);
        result.put("participants",rows.items().stream().map(r -> wire("personId",r.personId(),"displayName",r.displayName(),
                "checkInAt",wireTime(r.checkIn()),"checkOutAt",wireTime(r.checkOut()))).toList());
        result.put("nextCursor",rows.nextCursor());
        return result;
    }

    private static Map<String,Object> site(Site site) {
        return wire("sessionId",site.sessionId(),"category",site.category(),"title",site.title(),"attendanceMethod",site.attendanceMethod(),
                "startsAt",wireTime(site.startsAt()),"endsAt",wireTime(site.endsAt()));
    }

    private Site require(long actor,String session) {
        var rows=access(actor,store,authorization,people).sites(store,session,0,1);
        if(rows.isEmpty()) throw missing();
        return rows.get(0);
    }

    static void verify(ServiceHoursMapper store,ServiceHoursAuthorization authorization,PersonBusinessScopes people,
                       Session session,boolean out,String token,LocalDateTime now) {
        checkWindow(session,out,now);
        var issuer=store.currentIssuer(session.id(),out?"CHECK_OUT":"CHECK_IN",digest(token),now);
        if(issuer==null || access(issuer,store,authorization,people).sites(store,session.id(),0,1).isEmpty())
            throw state("二维码已失效，请重新扫码");
    }

    public Map<String,Object> issue(long actor,String session,JsonNode body) {
        fields(body,"event");
        var event = choice(body,"event",Set.of("CHECK_IN","CHECK_OUT"));
        people.lock(false);
        var target = hours.locked(session).session();
        require(actor,session);
        var now = store.now();
        checkWindow(target,"CHECK_OUT".equals(event),now);
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var last = "CHECK_OUT".equals(event) ? target.recognitionAvailableAt() : target.ends();
        var expires = now.plusSeconds(60).isBefore(last) ? now.plusSeconds(60) : last;
        store.closeCode(session);
        store.issueCode(session,event,digest(token),actor,expires);
        return wire("token",token,"expiresAt",wireTime(expires));
    }

    public void close(long actor,String session) {
        people.lock(false);
        hours.locked(session);
        require(actor,session);
        store.closeCode(session);
    }

    static void checkWindow(Session session,boolean out,LocalDateTime now) {
        if (!session.qr() || !ServiceAttendancePolicy.accepts(session.method(),session.starts(),session.ends(),out,now))
            throw state("当前不在扫码窗口");
    }

    static byte[] digest(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
