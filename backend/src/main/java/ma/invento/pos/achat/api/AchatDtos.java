package ma.invento.pos.achat.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import ma.invento.pos.achat.domain.ReglesAchat;
import ma.invento.pos.achat.domain.StatutCommande;
import ma.invento.pos.achat.infrastructure.FournisseursJdbc.Fournisseur;

/** Contrats de l'API des fournisseurs et des commandes. */
public final class AchatDtos {

    private AchatDtos() {}

    // ---------------------------------------------------------------- Fournisseurs

    /** @param produits nombre de produits rattachés à ce fournisseur */
    public record FournisseurDto(
            Long id,
            String nom,
            @Schema(nullable = true) String telephone,
            @Schema(nullable = true) String email,
            @Schema(nullable = true) String contact,
            @Schema(nullable = true) String adresse,
            @Schema(nullable = true) String note,
            boolean actif,
            int produits) {

        public static FournisseurDto depuis(Fournisseur f) {
            return new FournisseurDto(
                    f.id(),
                    f.nom(),
                    f.telephone(),
                    f.email(),
                    f.contact(),
                    f.adresse(),
                    f.note(),
                    f.actif(),
                    f.produits());
        }
    }

    /** Création ou modification ; {@code actif} absent vaut vrai. */
    public record FournisseurCommande(
            @Size(max = ReglesAchat.NOM_MAX) String nom,
            @Size(max = ReglesAchat.TELEPHONE_MAX) String telephone,
            @Size(max = ReglesAchat.EMAIL_MAX) String email,
            @Size(max = ReglesAchat.CONTACT_MAX) String contact,
            @Size(max = ReglesAchat.ADRESSE_MAX) String adresse,
            @Size(max = ReglesAchat.NOTE_MAX) String note,
            Boolean actif) {}

    public record SuppressionFournisseurDto(boolean supprime) {}

    // ---------------------------------------------------------------- Approvisionnement

    /** Fournisseur proposé pour un produit ; le principal est choisi d'office. */
    public record FournisseurProduitDto(
            Long id, String nom, @Schema(nullable = true) String email, boolean principal) {}

    /** Produit avec ses seuils et ses fournisseurs (principal en tête). */
    public record ProduitApproDto(
            Long id,
            String pid,
            String designation,
            String categorie,
            int stock,
            @Schema(nullable = true) Integer stockMin,
            @Schema(nullable = true) Integer stockMax,
            boolean enCommande,
            List<FournisseurProduitDto> fournisseurs) {}

    /** Produit à commander : stock au stock min ou en dessous, pas encore commandé. */
    public record ProduitACommanderDto(
            Long id,
            String pid,
            String designation,
            String categorie,
            int stock,
            int stockMin,
            @Schema(nullable = true) Integer stockMax,
            int quantiteProposee,
            List<FournisseurProduitDto> fournisseurs) {}

    /** Seuils et fournisseurs d'un produit, fixés par l'admin. */
    public record ApprovisionnementCommande(
            @PositiveOrZero Integer stockMin,
            @PositiveOrZero Integer stockMax,
            Long fournisseurPrincipalId,

            @NotNull @Size(max = ReglesAchat.AUTRES_FOURNISSEURS_MAX)
            List<@NotNull Long> autresFournisseurIds) {}

    /** Fait de {@code fournisseurId} le fournisseur principal de chaque produit (l'ancien principal reste proposé). */
    public record AssociationFournisseur(
            @NotNull Long fournisseurId,

            @NotEmpty @Size(max = ReglesAchat.ASSOCIATION_MAX)
            List<@NotNull Long> produitIds) {}

    /** Nombre de produits associés. */
    public record AssociationDto(int produits) {}

    // ---------------------------------------------------------------- Commandes

    public record LigneCommandeFournisseurDto(Long produitId, String pid, String designation, int quantite) {}

    public record CommandeFournisseurDto(
            Long id,
            Long fournisseurId,
            String fournisseur,
            StatutCommande statut,

            @Schema(nullable = true, description = "Adresse du bon envoyé, absente si commandé autrement")
            String email,

            @Schema(nullable = true) String note,
            String envoyeePar,
            Instant envoyeeLe,
            @Schema(nullable = true) String closePar,
            @Schema(nullable = true) Instant closeLe,
            List<LigneCommandeFournisseurDto> lignes) {}

    public record LigneNouvelleCommande(
            @NotNull Long produitId,
            @Min(1) @Max(ReglesAchat.QUANTITE_MAX) int quantite) {}

    /**
     * Nouvelle commande. {@code email} vrai : le bon part par email à {@code adresse} (celle du fournisseur
     * par défaut) ; faux : commande passée autrement (téléphone), seulement enregistrée.
     */
    public record NouvelleCommandeFournisseur(
            @NotNull Long fournisseurId,
            boolean email,
            @Size(max = ReglesAchat.EMAIL_MAX) String adresse,
            @Size(max = ReglesAchat.NOTE_MAX) String note,
            @NotEmpty @Size(max = ReglesAchat.LIGNES_MAX) List<@NotNull @Valid LigneNouvelleCommande> lignes) {}

    public record ClotureCommandeFournisseur(@NotNull StatutCommande statut) {}

    public record NombreDto(long produits) {}

    /** L'envoi d'email est-il configuré sur le serveur (compte SMTP) ? */
    public record EnvoiDto(boolean emailConfigure) {}
}
