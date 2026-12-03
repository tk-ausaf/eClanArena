package com.eclanarena.common;

import com.eclanarena.admin.AuditLog;
import com.eclanarena.clan.Clan;
import com.eclanarena.clan.OwnerInvite;
import com.eclanarena.leaderboard.Standing;
import com.eclanarena.membership.JoinRequest;
import com.eclanarena.membership.Membership;
import com.eclanarena.notification.Notification;
import com.eclanarena.ratings.RatingEvent;
import com.eclanarena.results.Match;
import com.eclanarena.subteam.Subteam;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.user.User;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Spring Data repositories, grouped in one place. Complex queries use MongoTemplate in the services. */
public final class Repos {
    private Repos() {}

    public interface UserRepo extends MongoRepository<User, String> {
        Optional<User> findByUsernameLower(String usernameLower);
        Optional<User> findByEmailLower(String emailLower);
        Optional<User> findByAuthProvidersTypeAndAuthProvidersSubject(String type, String subject);
        List<User> findByIdIn(Collection<String> ids);
        List<User> findByGlobalRole(String role);
    }

    public interface ClanRepo extends MongoRepository<Clan, String> {
        Optional<Clan> findBySlug(String slug);
        boolean existsBySlug(String slug);
        List<Clan> findByIdIn(Collection<String> ids);
    }

    public interface MembershipRepo extends MongoRepository<Membership, String> {
        Optional<Membership> findByClanIdAndUserId(String clanId, String userId);
        List<Membership> findByUserIdAndStatusOrderByJoinedAtAsc(String userId, String status);
        List<Membership> findByClanIdAndStatus(String clanId, String status);
        List<Membership> findByClanIdAndSubteamIdAndStatus(String clanId, String subteamId, String status);
        long countByClanIdAndStatus(String clanId, String status);
    }

    public interface SubteamRepo extends MongoRepository<Subteam, String> {
        List<Subteam> findByClanIdOrderByNameAsc(String clanId);
        Optional<Subteam> findByClanIdAndSlug(String clanId, String slug);
        boolean existsByClanIdAndSlug(String clanId, String slug);
        List<Subteam> findByIdIn(Collection<String> ids);
    }

    public interface JoinRequestRepo extends MongoRepository<JoinRequest, String> {
        Optional<JoinRequest> findByClanIdAndUserIdAndStatus(String clanId, String userId, String status);
        List<JoinRequest> findByClanIdAndStatusOrderByCreatedAtAsc(String clanId, String status);
        List<JoinRequest> findByUserIdAndStatus(String userId, String status);
    }

    public interface OwnerInviteRepo extends MongoRepository<OwnerInvite, String> {
        Optional<OwnerInvite> findByToken(String token);
        Optional<OwnerInvite> findFirstByClanId(String clanId);
        void deleteByClanId(String clanId);
    }

    public interface TournamentRepo extends MongoRepository<Tournament, String> {
        Optional<Tournament> findByHostClanIdAndSlug(String hostClanId, String slug);
        boolean existsByHostClanIdAndSlug(String hostClanId, String slug);
        List<Tournament> findByHostClanIdOrderByCreatedAtDesc(String hostClanId);
        List<Tournament> findByIdIn(Collection<String> ids);
        List<Tournament> findByStatusIn(Collection<String> statuses);
    }

    public interface EntryRepo extends MongoRepository<Entry, String> {
        List<Entry> findByTournamentIdOrderBySeedAscCreatedAtAsc(String tournamentId);
        List<Entry> findByTournamentIdAndStatusIn(String tournamentId, Collection<String> statuses);
        Optional<Entry> findByTournamentIdAndTypeAndRefId(String tournamentId, String type, String refId);
        List<Entry> findByRosterContains(String userId);
        List<Entry> findByTypeAndRefIdIn(String type, Collection<String> refIds);
        List<Entry> findByIdIn(Collection<String> ids);
        long countByTournamentIdAndStatusIn(String tournamentId, Collection<String> statuses);
    }

    public interface MatchRepo extends MongoRepository<Match, String> {
        List<Match> findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(String tournamentId);
        List<Match> findByTournamentIdAndBracketSlot(String tournamentId, String bracketSlot);
        List<Match> findByTournamentIdAndStage(String tournamentId, String stage);
    }

    public interface StandingRepo extends MongoRepository<Standing, String> {
        List<Standing> findByTournamentIdOrderByGroupIdAsc(String tournamentId);
        void deleteByTournamentId(String tournamentId);
    }

    public interface RatingEventRepo extends MongoRepository<RatingEvent, String> {
        List<RatingEvent> findBySubjectTypeAndSubjectIdOrderByOccurredAtAscGameOrderAsc(String type, String id);
        List<RatingEvent> findByMatchId(String matchId);
    }

    public interface NotificationRepo extends MongoRepository<Notification, String> {
        long countByUserIdAndReadFalse(String userId);
    }

    public interface AuditRepo extends MongoRepository<AuditLog, String> {}
}
