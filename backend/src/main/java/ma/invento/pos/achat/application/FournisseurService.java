package ma.invento.pos.achat.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import ma.invento.pos.achat.api.AchatDtos.FournisseurCommande;
import ma.invento.pos.achat.api.AchatDtos.FournisseurDto;
import ma.invento.pos.achat.domain.FicheFournisseur;
import ma.invento.pos.achat.domain.ReglesAchat;
import ma.invento.pos.achat.infrastructure.FournisseursJdbc;
import ma.invento.pos.achat.infrastructure.FournisseursJdbc.Fournisseur;
import ma.invento.pos.journal.application.JournalService;
import ma.invento.pos.journal.domain.ActionJournal;
import ma.invento.pos.shared.domain.ConflitException;
import ma.invento.pos.shared.domain.RessourceIntrouvableException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Liste des fournisseurs (Paramètres) : gérée par l'admin, consultée par tous pour commander. */
@Service
public class FournisseurService {

    private final FournisseursJdbc fournisseurs;
    private final JournalService journal;
    private final Clock clock;

    public FournisseurService(FournisseursJdbc fournisseurs, JournalService journal, Clock clock) {
        this.fournisseurs = fournisseurs;
        this.journal = journal;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<FournisseurDto> lister(boolean inactifs) {
        return fournisseurs.lister(inactifs).stream()
                .map(FournisseurDto::depuis)
                .toList();
    }

    @Transactional
    public FournisseurDto creer(FournisseurCommande commande, long adminId) {
        FicheFournisseur fiche = fiche(commande);
        if (fournisseurs.nomActifPris(fiche.nom(), null)) {
            throw new ConflitException("Le fournisseur " + fiche.nom() + " existe déjà.");
        }
        long id = fournisseurs.inserer(fiche, Instant.now(clock));
        journal.enregistrer(adminId, ActionJournal.FOURNISSEUR_CREE, fiche.nom());
        return FournisseurDto.depuis(charger(id));
    }

    @Transactional
    public FournisseurDto modifier(long id, FournisseurCommande commande, long adminId) {
        charger(id);
        FicheFournisseur fiche = fiche(commande);
        boolean actif = commande.actif() == null || commande.actif();
        if (actif && fournisseurs.nomActifPris(fiche.nom(), id)) {
            throw new ConflitException("Le fournisseur " + fiche.nom() + " existe déjà.");
        }
        fournisseurs.modifier(id, fiche, actif);
        journal.enregistrer(adminId, ActionJournal.FOURNISSEUR_MODIFIE, fiche.nom() + (actif ? "" : " (désactivé)"));
        return FournisseurDto.depuis(charger(id));
    }

    /**
     * Supprime un fournisseur à qui rien n'a été commandé (ses liens aux produits avec) ; sinon il est
     * seulement désactivé, ses commandes passées restent lisibles.
     *
     * @return vrai s'il a vraiment été supprimé
     */
    @Transactional
    public boolean supprimer(long id, long adminId) {
        Fournisseur fournisseur = charger(id);
        if (fournisseurs.aDesCommandes(id)) {
            fournisseurs.desactiver(id);
            journal.enregistrer(adminId, ActionJournal.FOURNISSEUR_MODIFIE, fournisseur.nom() + " (désactivé)");
            return false;
        }
        fournisseurs.supprimer(id);
        journal.enregistrer(adminId, ActionJournal.FOURNISSEUR_SUPPRIME, fournisseur.nom());
        return true;
    }

    private static FicheFournisseur fiche(FournisseurCommande c) {
        return ReglesAchat.fiche(c.nom(), c.telephone(), c.email(), c.contact(), c.adresse(), c.note());
    }

    private Fournisseur charger(long id) {
        return fournisseurs.parId(id).orElseThrow(() -> new RessourceIntrouvableException("Fournisseur introuvable."));
    }
}
