package ma.invento.pos.achat.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import ma.invento.pos.achat.domain.FicheFournisseur;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Fournisseurs et fournisseurs de chaque produit (un principal, d'autres facultatifs). */
@Component
public class FournisseursJdbc {

    public record Fournisseur(
            long id,
            String nom,
            String telephone,
            String email,
            String contact,
            String adresse,
            String note,
            boolean actif,
            int produits) {}

    /** Un fournisseur actif d'un produit. */
    public record Lien(long produitId, long fournisseurId, String nom, String email, boolean principal) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final String s;

    FournisseursJdbc(NamedParameterJdbcTemplate jdbc, @Value("${spring.flyway.default-schema}") String schema) {
        this.jdbc = jdbc;
        // Schéma issu de la configuration, jamais d'une saisie.
        this.s = schema + ".";
    }

    public List<Fournisseur> lister(boolean inactifs) {
        return jdbc.query(
                select() + " where f.actif or :inactifs order by f.actif desc, lower(f.nom), f.id",
                Map.of("inactifs", inactifs),
                (r, i) -> versFournisseur(r));
    }

    public Optional<Fournisseur> parId(long id) {
        return jdbc.query(select() + " where f.id = :id", Map.of("id", id), (r, i) -> versFournisseur(r)).stream()
                .findFirst();
    }

    public long inserer(FicheFournisseur f, Instant creeLe) {
        return jdbc.queryForObject(
                "insert into " + s + "fournisseur (nom, telephone, email, contact, adresse, note, cree_le)"
                        + " values (:nom, :tel, :email, :contact, :adresse, :note, :le) returning id",
                fiche(f).addValue("le", Timestamp.from(creeLe)),
                Long.class);
    }

    public void modifier(long id, FicheFournisseur f, boolean actif) {
        jdbc.update(
                "update " + s + "fournisseur set nom = :nom, telephone = :tel, email = :email, contact = :contact,"
                        + " adresse = :adresse, note = :note, actif = :actif where id = :id",
                fiche(f).addValue("id", id).addValue("actif", actif));
    }

    public void desactiver(long id) {
        jdbc.update("update " + s + "fournisseur set actif = false where id = :id", Map.of("id", id));
    }

    public void supprimer(long id) {
        jdbc.update("delete from " + s + "produit_fournisseur where fournisseur_id = :id", Map.of("id", id));
        jdbc.update("delete from " + s + "fournisseur where id = :id", Map.of("id", id));
    }

    /** Un fournisseur actif porte déjà ce nom (casse ignorée), hors {@code saufId}. */
    public boolean nomActifPris(String nom, Long saufId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from " + s + "fournisseur where actif and lower(nom) = lower(:nom)"
                        + " and id <> coalesce(cast(:sauf as bigint), -1))",
                new MapSqlParameterSource("nom", nom).addValue("sauf", saufId),
                Boolean.class));
    }

    /** Une commande a déjà été passée à ce fournisseur : il ne peut qu'être désactivé. */
    public boolean aDesCommandes(long id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from " + s + "commande_fournisseur where fournisseur_id = :id)",
                Map.of("id", id),
                Boolean.class));
    }

    /** Ceux des identifiants qui désignent un fournisseur actif. */
    public List<Long> actifsParmi(Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        return jdbc.queryForList(
                "select id from " + s + "fournisseur where actif and id in (:ids)", Map.of("ids", ids), Long.class);
    }

    // ---------------------------------------------------------------- Fournisseurs des produits

    /** Fournisseurs actifs des produits, le principal d'abord. */
    public List<Lien> liens(Collection<Long> produitIds) {
        if (produitIds.isEmpty()) return List.of();
        return jdbc.query(
                "select pf.produit_id, f.id, f.nom, f.email, pf.principal from " + s + "produit_fournisseur pf"
                        + " join " + s + "fournisseur f on f.id = pf.fournisseur_id"
                        + " where f.actif and pf.produit_id in (:ids)"
                        + " order by pf.produit_id, pf.principal desc, lower(f.nom)",
                Map.of("ids", produitIds),
                (r, i) -> new Lien(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4), r.getBoolean(5)));
    }

    /**
     * Le fournisseur devient le principal des produits actifs donnés ; leur ancien principal devient un
     * autre fournisseur. Renvoie le nombre de produits associés.
     */
    public int associerPrincipal(long fournisseurId, Collection<Long> produitIds) {
        MapSqlParameterSource p = new MapSqlParameterSource("f", fournisseurId).addValue("ids", produitIds);
        jdbc.update(
                "update " + s + "produit_fournisseur set principal = false"
                        + " where principal and fournisseur_id <> :f and produit_id in (:ids)",
                p);
        return jdbc.update(
                "insert into " + s + "produit_fournisseur (produit_id, fournisseur_id, principal)"
                        + " select id, :f, true from " + s + "produit where actif and id in (:ids)"
                        + " on conflict (produit_id, fournisseur_id) do update set principal = true",
                p);
    }

    /** Remplace les fournisseurs d'un produit ; {@code principalId} peut être absent. */
    public void remplacerLiens(long produitId, Long principalId, Collection<Long> autres) {
        jdbc.update("delete from " + s + "produit_fournisseur where produit_id = :p", Map.of("p", produitId));
        String insertion = "insert into " + s
                + "produit_fournisseur (produit_id, fournisseur_id, principal) values (:p, :f, :principal)";
        if (principalId != null) {
            jdbc.update(
                    insertion,
                    new MapSqlParameterSource("p", produitId)
                            .addValue("f", principalId)
                            .addValue("principal", true));
        }
        MapSqlParameterSource[] lignes = autres.stream()
                .filter(id -> !id.equals(principalId))
                .distinct()
                .map(id -> new MapSqlParameterSource("p", produitId)
                        .addValue("f", id)
                        .addValue("principal", false))
                .toArray(MapSqlParameterSource[]::new);
        if (lignes.length > 0) jdbc.batchUpdate(insertion, lignes);
    }

    private String select() {
        return "select f.id, f.nom, f.telephone, f.email, f.contact, f.adresse, f.note, f.actif,"
                + " (select count(*) from " + s + "produit_fournisseur pf where pf.fournisseur_id = f.id) produits"
                + " from " + s + "fournisseur f";
    }

    private static MapSqlParameterSource fiche(FicheFournisseur f) {
        return new MapSqlParameterSource("nom", f.nom())
                .addValue("tel", f.telephone())
                .addValue("email", f.email())
                .addValue("contact", f.contact())
                .addValue("adresse", f.adresse())
                .addValue("note", f.note());
    }

    private static Fournisseur versFournisseur(ResultSet r) throws SQLException {
        return new Fournisseur(
                r.getLong("id"),
                r.getString("nom"),
                r.getString("telephone"),
                r.getString("email"),
                r.getString("contact"),
                r.getString("adresse"),
                r.getString("note"),
                r.getBoolean("actif"),
                r.getInt("produits"));
    }
}
