package ma.invento.pos.tresorerie.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import ma.invento.pos.tresorerie.domain.MouvementTpe;
import ma.invento.pos.tresorerie.domain.StatutVersement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Versements entre la caisse principale et les caissiers. */
@Component
public class VersementsJdbc {

    /**
     * Versement avec le titulaire des deux comptes ; {@code caissierId} est l'utilisateur du côté
     * caissier, {@code versLaPrincipale} le sens. {@code versTiroir} : virement de la caisse principale vers
     * le tiroir de la session {@code sessionReceptionId} (sinon, vers le compte du caissier).
     */
    public record Versement(
            long id,
            long emetteurId,
            long recepteurId,
            boolean versLaPrincipale,
            long caissierId,
            String caissier,
            BigDecimal montant,
            BigDecimal montantEspeces,
            BigDecimal montantTpe,
            StatutVersement statut,
            String motif,
            Long sessionEmissionId,
            Long sessionReceptionId,
            BigDecimal tiroirEspeces,
            BigDecimal tiroirTpe,
            boolean versTiroir,
            boolean cloture,
            boolean autoValide,
            long creePar,
            Instant creeLe,
            Instant traiteLe) {}

    public record NouveauVersement(
            long emetteurId,
            long recepteurId,
            BigDecimal montant,
            BigDecimal montantEspeces,
            BigDecimal montantTpe,
            String motif,
            Long sessionEmissionId,
            Long sessionReceptionId,
            BigDecimal tiroirEspeces,
            BigDecimal tiroirTpe,
            boolean versTiroir,
            boolean cloture,
            UUID cle,
            long creePar,
            Instant creeLe) {}

    /** Versements en transit d'un compte : reçus (à valider par lui) et envoyés (à valider par l'autre). */
    public record EnTransit(int recusNombre, BigDecimal recusMontant, int envoyesNombre, BigDecimal envoyesMontant) {
        public static final EnTransit AUCUN = new EnTransit(0, BigDecimal.ZERO, 0, BigDecimal.ZERO);
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final String s;
    private final String selection;

    VersementsJdbc(NamedParameterJdbcTemplate jdbc, @Value("${spring.flyway.default-schema}") String schema) {
        this.jdbc = jdbc;
        // Schéma issu de la configuration, jamais d'une saisie.
        this.s = schema + ".";
        this.selection = "select v.id, v.emetteur_id, v.recepteur_id, r.type = 'PRINCIPALE' as vers_principale,"
                + " u.id as caissier_id, trim(u.prenom || ' ' || u.nom) as caissier, v.montant,"
                + " v.montant_especes, v.montant_tpe, v.statut, v.motif,"
                + " v.session_emission_id, v.session_reception_id, v.tiroir_especes, v.tiroir_tpe, v.vers_tiroir, v.cloture, v.auto_valide, v.cree_par, v.cree_le,"
                + " v.traite_le"
                + " from " + s + "versement v"
                + " join " + s + "compte_tresorerie e on e.id = v.emetteur_id"
                + " join " + s + "compte_tresorerie r on r.id = v.recepteur_id"
                + " join " + s + "utilisateur u on u.id = coalesce(e.utilisateur_id, r.utilisateur_id)";
    }

    public long inserer(NouveauVersement v) {
        return jdbc.queryForObject(
                "insert into " + s + "versement (emetteur_id, recepteur_id, montant, montant_especes, montant_tpe,"
                        + " statut, motif, session_emission_id, session_reception_id, tiroir_especes, tiroir_tpe,"
                        + " vers_tiroir, cloture, cle_idempotence, cree_par, cree_le) values (:emetteur, :recepteur,"
                        + " :montant, :especes, :tpe, 'EN_TRANSIT', :motif, :session, :sessionReception,"
                        + " :tiroirEspeces, :tiroirTpe, :versTiroir, :cloture, :cle, :creePar, :creeLe)"
                        + " returning id",
                new MapSqlParameterSource("emetteur", v.emetteurId())
                        .addValue("recepteur", v.recepteurId())
                        .addValue("montant", v.montant())
                        .addValue("especes", v.montantEspeces())
                        .addValue("tpe", v.montantTpe())
                        .addValue("motif", v.motif())
                        .addValue("session", v.sessionEmissionId())
                        .addValue("sessionReception", v.sessionReceptionId())
                        .addValue("tiroirEspeces", v.tiroirEspeces())
                        .addValue("tiroirTpe", v.tiroirTpe())
                        .addValue("versTiroir", v.versTiroir())
                        .addValue("cloture", v.cloture())
                        .addValue("cle", v.cle())
                        .addValue("creePar", v.creePar())
                        .addValue("creeLe", Timestamp.from(v.creeLe())),
                Long.class);
    }

    public Optional<Versement> parId(long id) {
        return premier(selection + " where v.id = :id", new MapSqlParameterSource("id", id));
    }

    /** Verrou de ligne : validation, refus et annulation d'un même versement ne se croisent pas. */
    public Optional<Versement> parIdPourMaj(long id) {
        return premier(selection + " where v.id = :id for update of v", new MapSqlParameterSource("id", id));
    }

    public Optional<Versement> parCle(UUID cle) {
        return premier(selection + " where v.cle_idempotence = :cle", new MapSqlParameterSource("cle", cle));
    }

    /** Passe un versement en transit à son statut final ; faux s'il a déjà été traité entre-temps. */
    public boolean traiter(long id, StatutVersement statut, String motif, boolean autoValide, long par, Instant le) {
        return jdbc.update(
                        "update " + s + "versement set statut = :statut, motif = coalesce(:motif, motif),"
                                + " auto_valide = :auto, traite_par = :par, traite_le = :le"
                                + " where id = :id and statut = 'EN_TRANSIT'",
                        new MapSqlParameterSource("id", id)
                                .addValue("statut", statut.name())
                                .addValue("motif", motif)
                                .addValue("auto", autoValide)
                                .addValue("par", par)
                                .addValue("le", Timestamp.from(le)))
                == 1;
    }

    /** Versements en transit reçus par un compte, du plus ancien au plus récent. */
    public List<Versement> enTransitVers(long compteId) {
        return jdbc.query(
                selection + " where v.recepteur_id = :c and v.statut = 'EN_TRANSIT' order by v.cree_le, v.id",
                new MapSqlParameterSource("c", compteId),
                (r, i) -> versVersement(r));
    }

    /** Versements d'un compte (dans les deux sens) créés depuis {@code depuis}, ou encore en transit. */
    public List<Versement> recentsDuCompte(long compteId, Instant depuis) {
        return jdbc.query(
                selection + " where (v.emetteur_id = :c or v.recepteur_id = :c)"
                        + " and (v.cree_le >= :depuis or v.statut = 'EN_TRANSIT')"
                        + " order by v.cree_le desc, v.id desc",
                new MapSqlParameterSource("c", compteId).addValue("depuis", Timestamp.from(depuis)),
                (r, i) -> versVersement(r));
    }

    /** Virements caisse encore en transit vers le tiroir d'une session, verrouillés (clôture). */
    public List<Versement> versTiroirEnTransitPourMaj(long sessionId) {
        return jdbc.query(
                selection + " where v.session_reception_id = :s and v.vers_tiroir and v.statut = 'EN_TRANSIT'"
                        + " order by v.id for update of v",
                new MapSqlParameterSource("s", sessionId),
                (r, i) -> versVersement(r));
    }

    /**
     * Argent entré dans le tiroir (part tiroir des versements validés pendant la session) et sorti (part
     * tiroir des versements envoyés pendant la session et ni refusés ni annulés : un refus ou une annulation
     * la remet dans le tiroir), hors versement de clôture : {reçu, versé espèces, versé TPE}.
     */
    public BigDecimal[] recuEtVerse(long sessionId) {
        return jdbc.queryForObject(
                "select coalesce(sum(tiroir_especes) filter (where session_reception_id = :s"
                        + " and statut = 'VALIDE'), 0) as recu,"
                        + " coalesce(sum(tiroir_especes) filter (where session_emission_id = :s and not cloture"
                        + " and statut in ('EN_TRANSIT', 'VALIDE')), 0) as verse_especes,"
                        + " coalesce(sum(tiroir_tpe) filter (where session_emission_id = :s and not cloture"
                        + " and statut in ('EN_TRANSIT', 'VALIDE')), 0) as verse_tpe"
                        + " from " + s + "versement where session_reception_id = :s or session_emission_id = :s",
                new MapSqlParameterSource("s", sessionId),
                (r, i) -> new BigDecimal[] {
                    r.getBigDecimal("recu"), r.getBigDecimal("verse_especes"), r.getBigDecimal("verse_tpe")
                });
    }

    /**
     * Tickets TPE encaissés par chaque utilisateur et pas encore versés, en une requête : ventes validées
     * payées par carte dans ses sessions et dettes de clients remboursées par TPE sur son compte (non
     * annulées) d'un côté, ses versements à la caisse principale ni refusés ni annulés de l'autre, par ordre
     * chronologique, en une requête. Un utilisateur sans aucun de ces mouvements est absent de la table.
     * {@code avecSessionOuverte} : compte aussi les ventes de la session ouverte (dû si elle était clôturée).
     */
    public Map<Long, List<MouvementTpe>> mouvementsTpe(Collection<Long> utilisateurIds, boolean avecSessionOuverte) {
        Map<Long, List<MouvementTpe>> resultat = new HashMap<>();
        if (utilisateurIds.isEmpty()) return resultat;
        jdbc.query(
                "select utilisateur_id, nature, montant from ("
                        + " select sc.caissier_id as utilisateur_id, 'ENCAISSEMENT' as nature, p.montant,"
                        + " coalesce(v.finalisee_le, v.cree_le) as le, v.id from " + s + "paiement p"
                        + " join " + s + "vente v on v.id = p.vente_id"
                        + " join " + s + "session_caisse sc on sc.id = v.session_caisse_id"
                        // Ventes d'une session close seulement : elles n'entrent au solde dû qu'à la clôture.
                        + " where p.mode = 'CARTE' and v.statut = 'VALIDEE'"
                        + (avecSessionOuverte ? "" : " and sc.fermeture is not null")
                        + " and sc.caissier_id in (:u)"
                        + " union all select m.utilisateur_id, 'ENCAISSEMENT', m.tpe, m.cree_le, m.id from " + s
                        + "mouvement_client m where m.type = 'REMBOURSEMENT' and not m.annule"
                        + " and not m.caisse_principale and m.tpe > 0 and m.utilisateur_id in (:u)"
                        + " union all select c.utilisateur_id, 'VERSEMENT', coalesce(v.montant_tpe, v.montant),"
                        + " v.cree_le, v.id from " + s + "versement v"
                        + " join " + s + "compte_tresorerie c on c.id = v.emetteur_id and c.type = 'CAISSIER'"
                        + " where v.statut in ('EN_TRANSIT', 'VALIDE') and c.utilisateur_id in (:u)"
                        + ") t order by utilisateur_id, le, id",
                new MapSqlParameterSource("u", utilisateurIds),
                r -> {
                    resultat.computeIfAbsent(r.getLong("utilisateur_id"), k -> new ArrayList<>())
                            .add(new MouvementTpe(
                                    MouvementTpe.Nature.valueOf(r.getString("nature")), r.getBigDecimal("montant")));
                });
        return resultat;
    }

    /** Versements en transit par compte de caissier (utilisateur), dans les deux sens. */
    public Map<Long, EnTransit> enTransitParCaissier() {
        Map<Long, EnTransit> resultat = new HashMap<>();
        jdbc.query(
                "select c.utilisateur_id,"
                        + " count(*) filter (where v.recepteur_id = c.id) as recus_nombre,"
                        + " coalesce(sum(v.montant) filter (where v.recepteur_id = c.id), 0) as recus_montant,"
                        + " count(*) filter (where v.emetteur_id = c.id) as envoyes_nombre,"
                        + " coalesce(sum(v.montant) filter (where v.emetteur_id = c.id), 0) as envoyes_montant"
                        + " from " + s + "versement v"
                        + " join " + s + "compte_tresorerie c on c.type = 'CAISSIER'"
                        + " and (c.id = v.emetteur_id or c.id = v.recepteur_id)"
                        + " where v.statut = 'EN_TRANSIT' group by c.utilisateur_id",
                r -> {
                    resultat.put(
                            r.getLong("utilisateur_id"),
                            new EnTransit(
                                    r.getInt("recus_nombre"),
                                    r.getBigDecimal("recus_montant"),
                                    r.getInt("envoyes_nombre"),
                                    r.getBigDecimal("envoyes_montant")));
                });
        return resultat;
    }

    private Optional<Versement> premier(String sql, MapSqlParameterSource parametres) {
        return jdbc.query(sql, parametres, (r, i) -> versVersement(r)).stream().findFirst();
    }

    private static Versement versVersement(ResultSet r) throws SQLException {
        return new Versement(
                r.getLong("id"),
                r.getLong("emetteur_id"),
                r.getLong("recepteur_id"),
                r.getBoolean("vers_principale"),
                r.getLong("caissier_id"),
                r.getString("caissier"),
                r.getBigDecimal("montant"),
                r.getBigDecimal("montant_especes"),
                r.getBigDecimal("montant_tpe"),
                StatutVersement.valueOf(r.getString("statut")),
                r.getString("motif"),
                r.getObject("session_emission_id", Long.class),
                r.getObject("session_reception_id", Long.class),
                r.getBigDecimal("tiroir_especes"),
                r.getBigDecimal("tiroir_tpe"),
                r.getBoolean("vers_tiroir"),
                r.getBoolean("cloture"),
                r.getBoolean("auto_valide"),
                r.getLong("cree_par"),
                instant(r, "cree_le"),
                instant(r, "traite_le"));
    }

    static Instant instant(ResultSet r, String colonne) throws SQLException {
        OffsetDateTime valeur = r.getObject(colonne, OffsetDateTime.class);
        return valeur == null ? null : valeur.toInstant();
    }
}
