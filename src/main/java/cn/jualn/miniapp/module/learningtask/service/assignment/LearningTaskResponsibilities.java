package cn.jualn.miniapp.module.learningtask.service.assignment;

import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.TaskRecipient;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.user.service.recipient.UserLearningTaskRecipientService;
import cn.jualn.miniapp.module.person.api.DeliveryBinding;
import java.util.HashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;

/** Resolves delivery without changing the immutable responsibility subject. Caller holds the Person gate. */
@Service
@RequiredArgsConstructor
@Transactional(propagation=Propagation.MANDATORY)
public class LearningTaskResponsibilities implements TaskRecipients {
    private final PersonBusinessScopes persons;
    private final UserLearningTaskRecipientService accounts;

    public TaskRecipient recipient(AssignmentSubject subject) {
        var binding = "PERSON".equals(subject.type()) ? persons.deliveryBinding(subject.personId()) : null;
        var candidate = candidate(subject, binding);
        if (candidate.availability() != null) return candidate;
        return checked(candidate, accounts.available(List.of(candidate.deliveryUserId())).contains(candidate.deliveryUserId()));
    }

    public List<TaskRecipient> recipients(List<AssignmentSubject> subjects) {
        var ids = subjects.stream().filter(s -> "PERSON".equals(s.type())).map(AssignmentSubject::personId).distinct().toList();
        var bindings = persons.deliveryBindings(ids);
        var candidates = subjects.stream().map(s -> candidate(s,
                "PERSON".equals(s.type()) ? bindings.get(s.personId()) : null)).toList();
        // Lock eligible accounts in stable user-id order, independently of the responsibility subject order.
        var users = candidates.stream().filter(r -> r.availability() == null)
                .map(TaskRecipient::deliveryUserId).distinct().sorted().toList();
        var available = new HashSet<Long>();
        for (int i = 0; i < users.size(); i += 100)
            available.addAll(accounts.available(users.subList(i, Math.min(i + 100, users.size()))));
        return candidates.stream().map(r -> r.availability() == null
                ? checked(r, available.contains(r.deliveryUserId())) : r).toList();
    }

    private TaskRecipient candidate(AssignmentSubject subject, DeliveryBinding binding) {
        if ("ACCOUNT".equals(subject.type())) return new TaskRecipient(subject, accountId(subject.userId()), null, null);
        if (!"PERSON".equals(subject.type())) throw missing();
        if (binding == null) return new TaskRecipient(subject, null, null, "PERSON_UNAVAILABLE");
        if (!"ACTIVE".equals(binding.status()))
            return new TaskRecipient(subject, binding.userId(), binding.bindingId(), "PERSON_UNAVAILABLE");
        if (binding.userId() == null) return new TaskRecipient(subject, null, null, "NO_BINDING");
        return new TaskRecipient(subject, binding.userId(), binding.bindingId(), null);
    }

    private TaskRecipient checked(TaskRecipient recipient, boolean available) {
        return new TaskRecipient(recipient.subject(), recipient.deliveryUserId(), recipient.bindingId(),
                available ? "AVAILABLE" : "ACCOUNT_UNAVAILABLE");
    }

    public String own(long user,AssignmentSubject subject) {
        var current=recipient(subject);
        if(!"AVAILABLE".equals(current.availability()) || !Long.valueOf(user).equals(current.deliveryUserId())) throw missing();
        return current.bindingId();
    }
    public String accountPerson(long user) {return persons.boundPerson(user);}
    private static long accountId(String value) {
        try {long user=Long.parseLong(value);if(user<=0 || !Long.toString(user).equals(value)) throw missing();return user;}
        catch(NumberFormatException failure) {throw missing();}
    }
}
