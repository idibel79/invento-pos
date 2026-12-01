package ma.invento.pos.achat.api;

import jakarta.validation.Valid;
import java.util.List;
import ma.invento.pos.achat.api.AchatDtos.FournisseurCommande;
import ma.invento.pos.achat.api.AchatDtos.FournisseurDto;
import ma.invento.pos.achat.api.AchatDtos.SuppressionFournisseurDto;
import ma.invento.pos.achat.application.FournisseurService;
import ma.invento.pos.identite.application.UtilisateurConnecte;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Fournisseurs : consultés par tous (choix du fournisseur d'une commande), gérés par l'admin. */
@RestController
@RequestMapping("/api/v1/fournisseurs")
class FournisseurController {

    private final FournisseurService fournisseurService;

    FournisseurController(FournisseurService fournisseurService) {
        this.fournisseurService = fournisseurService;
    }

    /** @param inactifs inclure les fournisseurs désactivés (écran Paramètres) */
    @GetMapping
    List<FournisseurDto> lister(@RequestParam(defaultValue = "false") boolean inactifs) {
        return fournisseurService.lister(inactifs);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    FournisseurDto creer(@Valid @RequestBody FournisseurCommande commande, @AuthenticationPrincipal Jwt jwt) {
        return fournisseurService.creer(
                commande, UtilisateurConnecte.depuis(jwt).id());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    FournisseurDto modifier(
            @PathVariable long id, @Valid @RequestBody FournisseurCommande commande, @AuthenticationPrincipal Jwt jwt) {
        return fournisseurService.modifier(
                id, commande, UtilisateurConnecte.depuis(jwt).id());
    }

    /** Supprime un fournisseur sans commande ; sinon il est seulement désactivé. */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    SuppressionFournisseurDto supprimer(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return new SuppressionFournisseurDto(
                fournisseurService.supprimer(id, UtilisateurConnecte.depuis(jwt).id()));
    }
}
