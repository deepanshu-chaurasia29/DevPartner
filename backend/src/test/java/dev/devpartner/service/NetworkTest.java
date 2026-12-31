package dev.devpartner.service;

import dev.devpartner.dto.Introduction;
import dev.devpartner.dto.SendChatMessage;
import dev.devpartner.model.*;
import dev.devpartner.repo.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import static dev.devpartner.model.ConnectionRequest.Status.ACCEPTED;
import static org.assertj.core.api.Assertions.*;

/** Two students use a real PostgreSQL test database.
 * <p>Responsibility — Check consent, unread state and both sides of relationship changes.
 */
@SpringBootTest
@Transactional
class NetworkTest {
    @Autowired ProfileRepository profiles;
    @Autowired ConnectionRequestService requests;
    @Autowired ChatService chat;
    @Autowired NetworkService network;
    @Autowired FeedbackService feedback;

    private AccountIdentity member(String skill, String... goals) {
        var identity = new AccountIdentity("github", UUID.randomUUID().toString(), "Member", "student", null);
        var profile = new Profile(identity);
        profile.replaceSkills(List.of(skill));
        profile.setStudent(new StudentDetails(Map.of(),List.of(goals),List.of(),List.of(),List.of()));
        profiles.saveAndFlush(profile);
        return identity;
    }

    private UUID key(AccountIdentity member) {
        return profiles.findById(member.accountId()).orElseThrow().getPublicId();
    }

    @Test
    void onlyRealOffersAllowAnIntroductionAndChatStillNeedsAcceptance() {
        var a = member("Java");
        var b = member("React","Project collaboration");
        assertThatThrownBy(() -> requests.send(a,key(b))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> requests.send(a,key(b),new Introduction("Project collaboration","Rust")))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> requests.send(a,key(b),new Introduction("Hackathon teammates","React")))
                .isInstanceOf(ResponseStatusException.class);
        var offer = new Introduction("Project collaboration","React");
        requests.send(a,key(b),offer);
        requests.send(a,key(b),offer);
        assertThat(network.counts(b.accountId()).incoming()).isOne();
        assertThat(requests.inbox(b).getFirst().introduction()).contains("React");
        assertThatThrownBy(() -> chat.history(a.accountId(),key(b),null)).isInstanceOf(ResponseStatusException.class);
        requests.respond(b,key(a),ACCEPTED);
        assertThat(chat.history(a.accountId(),key(b),null).messages()).isEmpty();
    }

    @Test
    void onlySenderCanWithdrawAndRecipientCannotAcceptAfterwards() {
        var a = member("Java");
        var b = member("Java");
        requests.send(a,key(b));
        assertThatThrownBy(() -> requests.close(b,key(a),"withdraw")).isInstanceOf(ResponseStatusException.class);
        requests.close(a,key(b),"withdraw");
        requests.close(a,key(b),"withdraw");
        assertThatThrownBy(() -> requests.respond(b,key(a),ACCEPTED)).isInstanceOf(ResponseStatusException.class);
        assertThat(network.counts(b.accountId()).incoming()).isZero();
    }

    @Test
    void readingOneMessageKeepsLaterMessagesUnreadAndBlockingStopsBothDirections() {
        var a = member("Java");
        var b = member("Java");
        requests.send(a,key(b));
        requests.respond(b,key(a),ACCEPTED);
        var msg = new SendChatMessage(key(b),UUID.randomUUID(),"first");
        var sent = chat.send(a.accountId(),msg);
        chat.send(a.accountId(),msg);
        chat.send(a.accountId(),new SendChatMessage(key(b),UUID.randomUUID(),"second"));
        assertThat(network.counts(b.accountId()).unread()).isEqualTo(2);
        assertThat(network.counts(a.accountId()).unread()).isZero();
        var first = Long.parseLong(sent.message().id());
        assertThat(chat.markRead(b.accountId(),key(a),first)).isTrue();
        assertThat(chat.markRead(b.accountId(),key(a),first)).isFalse();
        assertThat(network.page(b.accountId(),"partners",Long.MAX_VALUE,key(a)).selected().unread()).isOne();
        requests.close(b,key(a),"block");
        assertThat(network.counts(b.accountId()).unread()).isZero();
        assertThat(network.counts(a.accountId()).connected()).isZero();
        assertThatThrownBy(() -> chat.history(a.accountId(),key(b),null)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> chat.send(a.accountId(),msg)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> requests.send(a,key(b))).isInstanceOf(ResponseStatusException.class);
        feedback.apply(b.accountId(),key(a),"RESTORE");
        assertThat(requests.connections(a)).isEmpty();
    }

    @Test
    void directChatReachesOlderContactAndDisconnectionIsMutual() {
        var a = member("Java");
        var oldest = member("Java");
        for(int i=0;i<21;i++) {
            var peer = i==0 ? oldest : member("Java");
            requests.send(a,key(peer));
            requests.respond(peer,key(a),ACCEPTED);
        }
        var first = network.page(a.accountId(),"partners",Long.MAX_VALUE,key(oldest));
        assertThat(first.people()).hasSize(20).noneMatch(p -> p.developerKey().equals(key(oldest)));
        assertThat(first.selected().developerKey()).isEqualTo(key(oldest));
        var last = network.page(a.accountId(),"partners",Long.parseLong(first.next()),null);
        assertThat(last.people()).containsExactly(first.selected());
        requests.close(oldest,key(a),"disconnect");
        requests.close(oldest,key(a),"disconnect");
        assertThat(network.counts(a.accountId()).connected()).isEqualTo(20);
        assertThat(network.counts(oldest.accountId()).connected()).isZero();
    }
}
