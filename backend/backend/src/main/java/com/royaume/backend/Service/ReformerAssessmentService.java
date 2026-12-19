package com.royaume.backend.Service;

import com.royaume.backend.Entity.ReformerLevel;
import com.royaume.backend.Entity.Role;
import com.royaume.backend.Entity.User;
import com.royaume.backend.Repository.UserRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

@Service
public class ReformerAssessmentService {
    private final UserRepository users;
    private final JdbcTemplate jdbc;

    public ReformerAssessmentService(UserRepository users, JdbcTemplate jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    public record Answers(Practice pratique, Duration duree, Frequency frequence,
                          Recency derniereSeance, Autonomy autonomie) {}
    public enum Practice { JAMAIS, TAPIS_SEUL, REFORMER_SEUL, TAPIS_ET_REFORMER }
    public enum Duration { JAMAIS_PRATIQUE, PAS_REGULIERE, MOINS_3_MOIS, _3_A_6_MOIS, _6_A_12_MOIS, PLUS_12_MOIS }
    public enum Frequency { AUCUNE, MOINS_1_PAR_SEMAINE, ENVIRON_1_PAR_SEMAINE, _2_OU_PLUS_PAR_SEMAINE }
    public enum Recency { JAMAIS, MOINS_1_MOIS, _1_A_3_MOIS, _3_A_6_MOIS, _6_A_12_MOIS, PLUS_12_MOIS }
    public enum Autonomy { PAS_ENCORE_EVALUEE, DECOUVRE, GUIDAGE_FREQUENT, QUELQUES_RAPPELS, AUTONOME }

    public record Assessment(ReformerLevel suggestedLevel, ReformerLevel adminLevel,
                             ReformerLevel effectiveLevel, String modelVersion) {}
    public record Client(Long id, String prenom, String username, String phoneE164, Assessment assessment) {}

    public Assessment current(String email) {
        return find(client(users.findByEmail(email).orElseThrow(
                () -> AdminApiException.notFound("Compte introuvable."))).getId());
    }

    public Assessment find(Long userId) {
        return jdbc.query("SELECT * FROM reformer_assessments WHERE user_id = ?",
                (rs, row) -> assessment(rs), userId).stream().findFirst()
                .orElse(new Assessment(null, null, null, null));
    }

    @Transactional
    public Assessment submit(String email, Answers answers) {
        User user = client(users.findByEmail(email).orElseThrow(
                () -> AdminApiException.notFound("Compte introuvable.")));
        lockClient(user.getId());
        Assessment existing = find(user.getId());
        if (existing.suggestedLevel() != null || existing.adminLevel() != null) return existing;

        if (answers == null || answers.pratique() == null || answers.duree() == null
                || answers.frequence() == null || answers.derniereSeance() == null
                || answers.autonomie() == null) {
            throw AdminApiException.badRequest("Répondez aux cinq questions du questionnaire Reformer.");
        }
        boolean newToReformer = answers.pratique() == Practice.JAMAIS || answers.pratique() == Practice.TAPIS_SEUL;
        if (newToReformer && (answers.duree() != Duration.JAMAIS_PRATIQUE
                || answers.frequence() != Frequency.AUCUNE
                || answers.derniereSeance() != Recency.JAMAIS
                || answers.autonomie() != Autonomy.PAS_ENCORE_EVALUEE)) {
            throw AdminApiException.badRequest(
                    "Sans expérience Reformer, indiquez « Jamais pratiqué », « Aucune séance », "
                            + "« Jamais » et « Pas encore évaluée sur Reformer ».");
        }
        if (!newToReformer && (answers.duree() == Duration.JAMAIS_PRATIQUE
                || answers.derniereSeance() == Recency.JAMAIS
                || answers.autonomie() == Autonomy.PAS_ENCORE_EVALUEE)) {
            throw AdminApiException.badRequest(
                    "Les réponses « Jamais pratiqué », « Jamais » et « Pas encore évaluée » "
                            + "sont réservées aux personnes sans expérience Reformer.");
        }
        ReformerLevel level = newToReformer ? ReformerLevel.DECOUVERTE : ReformerDemoModel.predict(Map.of(
                "pratique", answers.pratique().name(), "duree", code(answers.duree()),
                "frequence", code(answers.frequence()), "derniere_seance", code(answers.derniereSeance()),
                "autonomie", code(answers.autonomie())));
        jdbc.update("""
                INSERT INTO reformer_assessments (user_id, pratique, duree, frequence,
                    derniere_seance, autonomie, suggested_level, model_version, questionnaire_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, user.getId(), answers.pratique().name(),
                code(answers.duree()), code(answers.frequence()),
                code(answers.derniereSeance()), code(answers.autonomie()),
                level.name(), newToReformer ? "initiation-v1" : "arbre-synthetique-v1");
        return find(user.getId());
    }

    public List<Client> clients() {
        return jdbc.query("""
                SELECT u.id, u.prenom, u.username, u.phone_e164,
                       a.suggested_level, a.admin_level, a.model_version
                FROM users u LEFT JOIN reformer_assessments a ON a.user_id = u.id
                WHERE u.role = 'USER' ORDER BY u.prenom, u.id
                """, (rs, row) -> new Client(rs.getLong("id"), rs.getString("prenom"),
                rs.getString("username"), rs.getString("phone_e164"), assessment(rs)));
    }

    @Transactional
    public Assessment assign(Long id, ReformerLevel level) {
        lockClient(id);
        int updated = jdbc.update("""
                UPDATE reformer_assessments SET admin_level = ?, admin_at = CURRENT_TIMESTAMP WHERE user_id = ?
                """, level.name(), id);
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO reformer_assessments (user_id, admin_level, admin_at)
                    VALUES (?, ?, CURRENT_TIMESTAMP)
                    """, id, level.name());
        }
        return find(id);
    }

    @Transactional
    public void updatePhone(Long id, String phone) {
        lockClient(id);
        jdbc.update("UPDATE users SET phone_e164 = ? WHERE id = ?", phone, id);
    }

    private void lockClient(Long id) {
        client(users.findLockedById(id).orElseThrow(() -> AdminApiException.notFound("Compte introuvable.")));
    }

    private static User client(User user) {
        if (user.getRole() != Role.USER) throw AdminApiException.forbidden("Cette action concerne les comptes clients.");
        return user;
    }

    private static Assessment assessment(ResultSet rs) throws SQLException {
        ReformerLevel proposed = level(rs.getString("suggested_level"));
        ReformerLevel manual = level(rs.getString("admin_level"));
        return new Assessment(proposed, manual,
                manual != null ? manual : proposed == ReformerLevel.AVANCE ? null : proposed,
                rs.getString("model_version"));
    }

    private static ReformerLevel level(String value) {
        return value == null ? null : ReformerLevel.valueOf(value);
    }

    private static String code(Enum<?> value) {
        String name = value.name();
        return name.startsWith("_") ? name.substring(1) : name;
    }
}
