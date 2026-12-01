package ma.invento.pos.achat.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import ma.invento.pos.achat.api.AchatDtos.ApprovisionnementCommande;
import ma.invento.pos.achat.api.AchatDtos.AssociationDto;
import ma.invento.pos.achat.api.AchatDtos.AssociationFournisseur;
import ma.invento.pos.achat.api.AchatDtos.ClotureCommandeFournisseur;
import ma.invento.pos.achat.api.AchatDtos.CommandeFournisseurDto;
import ma.invento.pos.achat.api.AchatDtos.EnvoiDto;
import ma.invento.pos.achat.api.AchatDtos.NombreDto;
import ma.invento.pos.achat.api.AchatDtos.NouvelleCommandeFournisseur;
import ma.invento.pos.achat.api.AchatDtos.ProduitACommanderDto;
import ma.invento.pos.achat.api.AchatDtos.ProduitApproDto;
import ma.invento.pos.achat.application.CommandeService;
import ma.invento.pos.achat.domain.StatutCommande;
import ma.invento.pos.identite.application.UtilisateurConnecte;
import ma.invento.pos.shared.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Réapprovisionnement : seuils et fournisseurs des produits fixés par l'admin ; liste « À commander »,
 * envoi et clôture des commandes ouverts à tous les utilisateurs.
 */
@RestController
@RequestMapping("/api/v1/approvisionnement")
@Validated
class CommandeController {

    private final CommandeService commandeService;

    CommandeController(CommandeService commandeService) {
        this.commandeService = commandeService;
    }

    @GetMapping("/produits")
    @PreAuthorize("hasRole('ADMIN')")
    PageResponse<ProduitApproDto> produits(
            @RequestParam(required = false) @Size(max = 120) String recherche,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int taille) {
        return commandeService.produits(recherche, page, taille);
    }

    @PutMapping("/produits/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    ProduitApproDto modifier(
            @PathVariable long id,
            @Valid @RequestBody ApprovisionnementCommande commande,
            @AuthenticationPrincipal Jwt jwt) {
        return commandeService.modifierApprovisionnement(
                id, commande, UtilisateurConnecte.depuis(jwt).id());
    }

    /** Associe des produits (ex. tous ceux sans fournisseur d'une catégorie) à un fournisseur principal. */
    @PostMapping("/produits/fournisseur")
    @PreAuthorize("hasRole('ADMIN')")
    AssociationDto associer(@Valid @RequestBody AssociationFournisseur association, @AuthenticationPrincipal Jwt jwt) {
        return new AssociationDto(commandeService.associer(
                association.fournisseurId(),
                association.produitIds(),
                UtilisateurConnecte.depuis(jwt).id()));
    }

    @GetMapping("/a-commander")
    List<ProduitACommanderDto> aCommander() {
        return commandeService.aCommander();
    }

    /** Nombre de produits à commander : notification de la barre de caisse, sans charger la liste. */
    @GetMapping("/a-commander/nombre")
    NombreDto nombreACommander() {
        return new NombreDto(commandeService.nombreACommander());
    }

    @GetMapping("/envoi")
    EnvoiDto envoi() {
        return new EnvoiDto(commandeService.emailConfigure());
    }

    /** @param statut commandes de ce statut, toutes si absent (en cours : toutes ; closes : les 300 plus récentes) */
    @GetMapping("/commandes")
    List<CommandeFournisseurDto> commandes(@RequestParam(required = false) StatutCommande statut) {
        return commandeService.commandes(statut);
    }

    @PostMapping("/commandes")
    @ResponseStatus(HttpStatus.CREATED)
    CommandeFournisseurDto envoyer(
            @Valid @RequestBody NouvelleCommandeFournisseur commande, @AuthenticationPrincipal Jwt jwt) {
        return commandeService.envoyer(commande, UtilisateurConnecte.depuis(jwt).id());
    }

    @PostMapping("/commandes/{id}/cloture")
    CommandeFournisseurDto clore(
            @PathVariable long id,
            @Valid @RequestBody ClotureCommandeFournisseur commande,
            @AuthenticationPrincipal Jwt jwt) {
        return commandeService.clore(
                id, commande.statut(), UtilisateurConnecte.depuis(jwt).id());
    }
}
