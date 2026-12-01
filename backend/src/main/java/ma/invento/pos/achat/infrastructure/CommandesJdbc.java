package ma.invento.pos.achat.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import ma.invento.pos.achat.domain.StatutCommande;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Seuils de stock des produits, liste « À commander » et commandes fournisseurs. Un produit n'est que dans
 * une commande en cours à la fois : l'index unique sur les lignes en cours l'impose, même entre deux envois
 * simultanés.
 */
@Component
public class CommandesJdbc {

    /** Produit vu par l'écran d'approvisionnement ; {@code enCommande} : dans une commande en cours. */
    public record ProduitAppro(
            long id,
            String pid,
            String designation,
            String categorie,
            int stock,
            Integer stockMin,
            Integer stockMax,
            boolean actif,
            boolean enCommande) {}

    public record Commande(
            long id,
            long fournisseurId,
            String fournisseur,
            StatutCommande statut,
            String email,
            String note,
            String envoyeePar,
            Instant envoyeeLe,
            String closePar,
            Instant closeLe) {}

    public record Ligne(long commandeId, long produitId, String pid, String designation, int quantite) {}

    public record NouvelleLigne(long produitId, String pid, String designation, int quantite) {}

    private static final int A_COMMANDER_MAX = 20_000;

    private final NamedParameterJdbcTemplate jdbc;
    private final String s;

    CommandesJdbc(NamedParameterJdbcTemplate jdbc, @Value("${spring.flyway.default-schema}") String schema) {
        this.jdbc = jdbc;
        // Schéma issu de la configuration, jamais d'une saisie.
        this.s = schema + ".";
    }

    // ---------------------------------------------------------------- Produits et seuils

    /** Produits actifs au stock min ou en dessous, hors produits déjà dans une commande en cours. */
    public List<ProduitAppro> aCommander() {
        return jdbc.query(
                selectProduit() + " where p.actif and p.stock_min is not null and p.stock <= p.stock_min"
                        + " and not exists (select 1 from " + s + "ligne_commande_fournisseur l"
                        + " where l.produit_id = p.id and l.en_cours)"
                        + " order by lower(p.designation), p.id limit " + A_COMMANDER_MAX,
                Map.of(),
                (r, i) -> versProduit(r));
    }

    /** Nombre de produits à commander (même règle que {@link #aCommander}), pour la notification de la caisse. */
    public long compterACommander() {
        Long n = jdbc.queryForObject(
                "select count(*) from " + s + "produit p where p.actif and p.stock_min is not null"
                        + " and p.stock <= p.stock_min and not exists (select 1 from " + s
                        + "ligne_commande_fournisseur l where l.produit_id = p.id and l.en_cours)",
                Map.of(),
                Long.class);
        return n == null ? 0 : n;
    }

    /** Produits actifs par désignation ; {@code recherche} filtre sur la désignation ou le PID. */
    public List<ProduitAppro> produits(String recherche, int page, int taille) {
        return jdbc.query(
                selectProduit() + filtreProduits() + " order by lower(p.designation), p.id limit :taille offset :debut",
                filtre(recherche).addValue("taille", taille).addValue("debut", (long) page * taille),
                (r, i) -> versProduit(r));
    }

    public long compterProduits(String recherche) {
        Long total = jdbc.queryForObject(
                "select count(*) from " + s + "produit p" + filtreProduits(), filtre(recherche), Long.class);
        return total == null ? 0 : total;
    }

    public Optional<ProduitAppro> produit(long id) {
        return jdbc.query(selectProduit() + " where p.id = :id", Map.of("id", id), (r, i) -> versProduit(r)).stream()
                .findFirst();
    }

    public List<ProduitAppro> produits(Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        return jdbc.query(selectProduit() + " where p.id in (:ids)", Map.of("ids", ids), (r, i) -> versProduit(r));
    }

    /** Les seuils sont indépendants du stock : modifiés sans toucher à la version du produit. */
    public void modifierSeuils(long produitId, Integer stockMin, Integer stockMax, Instant maintenant) {
        jdbc.update(
                "update " + s + "produit set stock_min = :min, stock_max = :max, modifie_le = :le where id = :id",
                new MapSqlParameterSource("id", produitId)
                        .addValue("min", stockMin, java.sql.Types.INTEGER)
                        .addValue("max", stockMax, java.sql.Types.INTEGER)
                        .addValue("le", Timestamp.from(maintenant)));
    }

    // ---------------------------------------------------------------- Commandes

    public long insererCommande(long fournisseurId, String email, String note, long par, Instant le) {
        return jdbc.queryForObject(
                "insert into " + s + "commande_fournisseur (fournisseur_id, email, note, envoyee_par, envoyee_le)"
                        + " values (:f, :email, :note, :par, :le) returning id",
                new MapSqlParameterSource("f", fournisseurId)
                        .addValue("email", email)
                        .addValue("note", note)
                        .addValue("par", par)
                        .addValue("le", Timestamp.from(le)),
                Long.class);
    }

    public void insererLignes(long commandeId, List<NouvelleLigne> lignes) {
        jdbc.batchUpdate(
                "insert into " + s + "ligne_commande_fournisseur (commande_id, produit_id, pid, designation, quantite)"
                        + " values (:c, :p, :pid, :designation, :q)",
                lignes.stream()
                        .map(l -> new MapSqlParameterSource("c", commandeId)
                                .addValue("p", l.produitId())
                                .addValue("pid", l.pid())
                                .addValue("designation", l.designation())
                                .addValue("q", l.quantite()))
                        .toArray(MapSqlParameterSource[]::new));
    }

    /** Commande dont l'email n'a pas pu partir : effacée, ses produits reviennent dans « À commander ». */
    public void supprimerCommande(long id) {
        jdbc.update("delete from " + s + "commande_fournisseur where id = :id", Map.of("id", id));
    }

    /** Désignations des produits déjà dans une commande en cours. */
    public List<String> dejaEnCommande(Collection<Long> produitIds) {
        if (produitIds.isEmpty()) return List.of();
        return jdbc.queryForList(
                "select designation from " + s + "ligne_commande_fournisseur where en_cours and produit_id in (:ids)"
                        + " order by lower(designation)",
                Map.of("ids", produitIds),
                String.class);
    }

    /**
     * Commandes d'un statut (toutes si {@code statut} est absent), les en cours d'abord, puis de la plus récente
     * à la plus ancienne.
     */
    public List<Commande> commandes(StatutCommande statut, int limite) {
        return jdbc.query(
                selectCommande() + " where (cast(:statut as varchar) is null or c.statut = :statut)"
                        + " order by c.statut = 'EN_COURS' desc, c.envoyee_le desc, c.id desc limit :limite",
                new MapSqlParameterSource("statut", statut == null ? null : statut.name()).addValue("limite", limite),
                (r, i) -> versCommande(r));
    }

    public Optional<Commande> commande(long id) {
        return jdbc.query(selectCommande() + " where c.id = :id", Map.of("id", id), (r, i) -> versCommande(r)).stream()
                .findFirst();
    }

    public List<Ligne> lignes(Collection<Long> commandeIds) {
        if (commandeIds.isEmpty()) return List.of();
        return jdbc.query(
                "select commande_id, produit_id, pid, designation, quantite from " + s + "ligne_commande_fournisseur"
                        + " where commande_id in (:ids) order by commande_id, lower(designation), id",
                Map.of("ids", commandeIds),
                (r, i) -> new Ligne(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4), r.getInt(5)));
    }

    /** Clôt une commande en cours et libère ses produits ; faux si elle était déjà close. */
    public boolean clore(long id, StatutCommande statut, long par, Instant le) {
        int modifiees = jdbc.update(
                "update " + s + "commande_fournisseur set statut = :statut, close_par = :par, close_le = :le"
                        + " where id = :id and statut = 'EN_COURS'",
                new MapSqlParameterSource("id", id)
                        .addValue("statut", statut.name())
                        .addValue("par", par)
                        .addValue("le", Timestamp.from(le)));
        if (modifiees == 0) return false;
        jdbc.update(
                "update " + s + "ligne_commande_fournisseur set en_cours = false where commande_id = :id",
                Map.of("id", id));
        return true;
    }

    // ---------------------------------------------------------------- Lecture

    private String selectProduit() {
        return "select p.id, p.pid, p.designation, cat.nom categorie, p.stock, p.stock_min, p.stock_max, p.actif,"
                + " exists (select 1 from " + s + "ligne_commande_fournisseur l where l.produit_id = p.id"
                + " and l.en_cours) en_commande from " + s + "produit p join " + s
                + "categorie cat on cat.id = p.categorie_id";
    }

    private static String filtreProduits() {
        return " where p.actif and (cast(:motif as varchar) is null or lower(p.designation) like :motif"
                + " or lower(p.pid) like :motif)";
    }

    private static MapSqlParameterSource filtre(String recherche) {
        String motif = recherche == null || recherche.isBlank()
                ? null
                : "%"
                        + recherche
                                .strip()
                                .toLowerCase()
                                .replace("\\", "\\\\")
                                .replace("%", "\\%")
                                .replace("_", "\\_") + "%";
        return new MapSqlParameterSource("motif", motif);
    }

    private String selectCommande() {
        return "select c.id, c.fournisseur_id, f.nom fournisseur, c.statut, c.email, c.note, c.envoyee_le,"
                + " c.close_le, ue.prenom || ' ' || ue.nom envoyee_par, uc.prenom || ' ' || uc.nom close_par"
                + " from " + s + "commande_fournisseur c join " + s + "fournisseur f on f.id = c.fournisseur_id"
                + " join " + s + "utilisateur ue on ue.id = c.envoyee_par"
                + " left join " + s + "utilisateur uc on uc.id = c.close_par";
    }

    private static ProduitAppro versProduit(ResultSet r) throws SQLException {
        return new ProduitAppro(
                r.getLong("id"),
                r.getString("pid"),
                r.getString("designation"),
                r.getString("categorie"),
                r.getInt("stock"),
                r.getObject("stock_min", Integer.class),
                r.getObject("stock_max", Integer.class),
                r.getBoolean("actif"),
                r.getBoolean("en_commande"));
    }

    private static Commande versCommande(ResultSet r) throws SQLException {
        Timestamp close = r.getTimestamp("close_le");
        return new Commande(
                r.getLong("id"),
                r.getLong("fournisseur_id"),
                r.getString("fournisseur"),
                StatutCommande.valueOf(r.getString("statut")),
                r.getString("email"),
                r.getString("note"),
                r.getString("envoyee_par"),
                r.getTimestamp("envoyee_le").toInstant(),
                r.getString("close_par"),
                close == null ? null : close.toInstant());
    }
}
