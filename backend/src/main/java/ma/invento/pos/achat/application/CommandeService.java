package ma.invento.pos.achat.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import ma.invento.pos.achat.api.AchatDtos.ApprovisionnementCommande;
import ma.invento.pos.achat.api.AchatDtos.CommandeFournisseurDto;
import ma.invento.pos.achat.api.AchatDtos.FournisseurProduitDto;
import ma.invento.pos.achat.api.AchatDtos.LigneCommandeFournisseurDto;
import ma.invento.pos.achat.api.AchatDtos.LigneNouvelleCommande;
import ma.invento.pos.achat.api.AchatDtos.NouvelleCommandeFournisseur;
import ma.invento.pos.achat.api.AchatDtos.ProduitACommanderDto;
import ma.invento.pos.achat.api.AchatDtos.ProduitApproDto;
import ma.invento.pos.achat.domain.BonDeCommande;
import ma.invento.pos.achat.domain.ReglesAchat;
import ma.invento.pos.achat.domain.StatutCommande;
import ma.invento.pos.achat.infrastructure.CommandesJdbc;
import ma.invento.pos.achat.infrastructure.CommandesJdbc.Commande;
import ma.invento.pos.achat.infrastructure.CommandesJdbc.Ligne;
import ma.invento.pos.achat.infrastructure.CommandesJdbc.NouvelleLigne;
import ma.invento.pos.achat.infrastructure.CommandesJdbc.ProduitAppro;
import ma.invento.pos.achat.infrastructure.EnvoiEmail;
import ma.invento.pos.achat.infrastructure.FournisseursJdbc;
import ma.invento.pos.achat.infrastructure.FournisseursJdbc.Fournisseur;
import ma.invento.pos.achat.infrastructure.FournisseursJdbc.Lien;
import ma.invento.pos.catalogue.domain.SeuilsStock;
import ma.invento.pos.journal.application.JournalService;
import ma.invento.pos.journal.domain.ActionJournal;
import ma.invento.pos.parametre.application.ParametreService;
import ma.invento.pos.parametre.application.ParametreService.Parametres;
import ma.invento.pos.shared.api.PageResponse;
import ma.invento.pos.shared.domain.ConflitException;
import ma.invento.pos.shared.domain.RegleMetierException;
import ma.invento.pos.shared.domain.RessourceIntrouvableException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Réapprovisionnement : seuils et fournisseurs des produits (admin), liste « À commander », commandes
 * envoyées par email et leur clôture (tout utilisateur). La marchandise n'est pas réceptionnée ici : le
 * stock arrive de l'inventaire de l'app Invento.
 */
@Service
public class CommandeService {

    private static final int CLOSES_MAX = 300;

    private final CommandesJdbc commandes;
    private final FournisseursJdbc fournisseurs;
    private final EnvoiEmail envoiEmail;
    private final ParametreService parametres;
    private final JournalService journal;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public CommandeService(
            CommandesJdbc commandes,
            FournisseursJdbc fournisseurs,
            EnvoiEmail envoiEmail,
            ParametreService parametres,
            JournalService journal,
            PlatformTransactionManager transactions,
            Clock clock) {
        this.commandes = commandes;
        this.fournisseurs = fournisseurs;
        this.envoiEmail = envoiEmail;
        this.parametres = parametres;
        this.journal = journal;
        this.transaction = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    public boolean emailConfigure() {
        return envoiEmail.estConfigure();
    }

    // ---------------------------------------------------------------- Seuils et fournisseurs des produits

    @Transactional(readOnly = true)
    public PageResponse<ProduitApproDto> produits(String recherche, int page, int taille) {
        long total = commandes.compterProduits(recherche);
        List<ProduitAppro> produits = commandes.produits(recherche, page, taille);
        Map<Long, List<FournisseurProduitDto>> liens =
                liens(produits.stream().map(ProduitAppro::id).toList());
        return new PageResponse<>(produits.stream().map(p -> versDto(p, liens)).toList(), page, taille, total, (int)
                ((total + taille - 1) / taille));
    }

    @Transactional
    public ProduitApproDto modifierApprovisionnement(long produitId, ApprovisionnementCommande c, long adminId) {
        ProduitAppro produit = commandes
                .produit(produitId)
                .orElseThrow(() -> new RessourceIntrouvableException("Produit introuvable."));
        SeuilsStock.erreur(c.stockMin(), c.stockMax()).ifPresent(erreur -> {
            throw new RegleMetierException(erreur);
        });
        Set<Long> voulus = new HashSet<>(c.autresFournisseurIds());
        if (c.fournisseurPrincipalId() != null) voulus.add(c.fournisseurPrincipalId());
        if (fournisseurs.actifsParmi(voulus).size() != voulus.size()) {
            throw new RessourceIntrouvableException("Fournisseur introuvable ou désactivé.");
        }
        Long principal = c.fournisseurPrincipalId();
        if (principal == null && !c.autresFournisseurIds().isEmpty()) {
            throw new RegleMetierException("Choisissez le fournisseur principal parmi les fournisseurs du produit.");
        }
        commandes.modifierSeuils(produitId, c.stockMin(), c.stockMax(), Instant.now(clock));
        fournisseurs.remplacerLiens(produitId, principal, c.autresFournisseurIds());
        journal.enregistrer(
                adminId,
                ActionJournal.PRODUIT_MODIFIE,
                produit.pid() + " : stock min " + texte(c.stockMin()) + ", stock max " + texte(c.stockMax()) + ", "
                        + voulus.size() + " fournisseur(s)");
        ProduitAppro relu = commandes.produit(produitId).orElseThrow();
        return versDto(relu, liens(List.of(produitId)));
    }

    /**
     * Associe en une fois des produits à un fournisseur, qui devient leur principal ; un ancien principal
     * reste proposé comme autre fournisseur. Sert à équiper les produits importés sans fournisseur.
     */
    @Transactional
    public int associer(long fournisseurId, Collection<Long> produitIds, long adminId) {
        Fournisseur fournisseur = fournisseurs
                .parId(fournisseurId)
                .filter(Fournisseur::actif)
                .orElseThrow(() -> new RessourceIntrouvableException("Fournisseur introuvable ou désactivé."));
        int associes = fournisseurs.associerPrincipal(fournisseurId, new LinkedHashSet<>(produitIds));
        journal.enregistrer(
                adminId, ActionJournal.PRODUIT_MODIFIE, associes + " produit(s) associé(s) à " + fournisseur.nom());
        return associes;
    }

    // ---------------------------------------------------------------- À commander

    /** Produits au stock min ou en dessous, pas encore dans une commande en cours. */
    @Transactional(readOnly = true)
    public List<ProduitACommanderDto> aCommander() {
        List<ProduitAppro> produits = commandes.aCommander();
        Map<Long, List<FournisseurProduitDto>> liens =
                liens(produits.stream().map(ProduitAppro::id).toList());
        return produits.stream()
                .map(p -> new ProduitACommanderDto(
                        p.id(),
                        p.pid(),
                        p.designation(),
                        p.categorie(),
                        p.stock(),
                        p.stockMin(),
                        p.stockMax(),
                        SeuilsStock.quantiteProposee(p.stock(), p.stockMin(), p.stockMax()),
                        liens.getOrDefault(p.id(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public long nombreACommander() {
        return commandes.compterACommander();
    }

    // ---------------------------------------------------------------- Commandes

    @Transactional(readOnly = true)
    public List<CommandeFournisseurDto> commandes(StatutCommande statut) {
        // Toutes les commandes en cours ; pour les autres, les plus récentes seulement.
        int limite = statut == StatutCommande.EN_COURS ? Integer.MAX_VALUE : CLOSES_MAX;
        return avecLignes(commandes.commandes(statut, limite));
    }

    /**
     * Enregistre la commande puis envoie le bon par email, hors transaction (le serveur d'envoi peut être
     * lent). Ses produits sortent aussitôt de « À commander » ; si l'email ne part pas, la commande est
     * effacée et ils y reviennent.
     */
    public CommandeFournisseurDto envoyer(NouvelleCommandeFournisseur c, long utilisateurId) {
        Preparation preparation = transaction.execute(statut -> preparer(c, utilisateurId));
        if (preparation.adresse() != null) {
            try {
                envoyerEmail(preparation);
            } catch (RuntimeException e) {
                transaction.executeWithoutResult(statut -> commandes.supprimerCommande(preparation.commandeId()));
                throw e;
            }
        }
        return transaction.execute(statut -> {
            journal.enregistrer(
                    utilisateurId,
                    ActionJournal.COMMANDE_FOURNISSEUR_ENVOYEE,
                    "Commande n° " + preparation.commandeId() + " à "
                            + preparation.fournisseur().nom() + ", "
                            + preparation.lignes().size() + " produit(s)"
                            + (preparation.adresse() == null ? ", sans email" : ", par email"));
            return lire(preparation.commandeId());
        });
    }

    /** Clôt une commande en cours, marchandise reçue ou non : ses produits peuvent être recommandés. */
    @Transactional
    public CommandeFournisseurDto clore(long id, StatutCommande statut, long utilisateurId) {
        if (statut == StatutCommande.EN_COURS) {
            throw new RegleMetierException("Choisissez « reçue » ou « annulée » pour clore la commande.");
        }
        Commande commande =
                commandes.commande(id).orElseThrow(() -> new RessourceIntrouvableException("Commande introuvable."));
        if (!commandes.clore(id, statut, utilisateurId, Instant.now(clock))) {
            throw new ConflitException("Cette commande est déjà close.");
        }
        journal.enregistrer(
                utilisateurId,
                ActionJournal.COMMANDE_FOURNISSEUR_CLOSE,
                "Commande n° " + id + " à " + commande.fournisseur() + " : "
                        + (statut == StatutCommande.RECUE ? "reçue" : "annulée"));
        return lire(id);
    }

    private record Preparation(
            long commandeId, Fournisseur fournisseur, String adresse, String note, List<NouvelleLigne> lignes) {}

    private Preparation preparer(NouvelleCommandeFournisseur c, long utilisateurId) {
        Fournisseur fournisseur = fournisseurs
                .parId(c.fournisseurId())
                .filter(Fournisseur::actif)
                .orElseThrow(() -> new RessourceIntrouvableException("Fournisseur introuvable ou désactivé."));
        String adresse = null;
        if (c.email()) {
            adresse = ReglesAchat.email(
                    c.adresse() != null && !c.adresse().isBlank() ? c.adresse() : fournisseur.email());
            if (adresse == null) {
                throw new RegleMetierException(fournisseur.nom() + " n'a pas d'email : saisissez l'adresse d'envoi.");
            }
            if (!envoiEmail.estConfigure()) {
                throw new RegleMetierException(
                        "L'envoi d'email n'est pas configuré sur le serveur : commandez sans email pour l'instant.");
            }
        }
        String note = ReglesAchat.facultatif(c.note(), ReglesAchat.NOTE_MAX, "La note");
        List<NouvelleLigne> lignes = lignes(c.lignes());
        List<String> deja = commandes.dejaEnCommande(
                lignes.stream().map(NouvelleLigne::produitId).toList());
        if (!deja.isEmpty()) throw dejaCommande(deja);
        long id = commandes.insererCommande(fournisseur.id(), adresse, note, utilisateurId, Instant.now(clock));
        try {
            commandes.insererLignes(id, lignes);
        } catch (DataIntegrityViolationException e) {
            // Commandé au même instant par un autre poste (la transaction est perdue, pas de relecture).
            throw dejaCommande(List.of());
        }
        return new Preparation(id, fournisseur, adresse, note, lignes);
    }

    private List<NouvelleLigne> lignes(List<LigneNouvelleCommande> demandees) {
        Set<Long> ids = new LinkedHashSet<>();
        for (LigneNouvelleCommande l : demandees) {
            ReglesAchat.verifierQuantite(l.quantite());
            if (!ids.add(l.produitId()))
                throw new RegleMetierException("Un produit figure deux fois dans la commande.");
        }
        Map<Long, ProduitAppro> produits = commandes.produits(ids).stream()
                .filter(ProduitAppro::actif)
                .collect(Collectors.toMap(ProduitAppro::id, Function.identity()));
        if (produits.size() != ids.size()) throw new RessourceIntrouvableException("Produit introuvable ou désactivé.");
        return demandees.stream()
                .map(l -> {
                    ProduitAppro p = produits.get(l.produitId());
                    return new NouvelleLigne(p.id(), p.pid(), p.designation(), l.quantite());
                })
                .toList();
    }

    private static ConflitException dejaCommande(List<String> designations) {
        String liste = designations.isEmpty()
                ? ""
                : " : " + String.join(", ", designations.stream().limit(5).toList())
                        + (designations.size() > 5 ? "…" : "");
        return new ConflitException("Déjà commandé, en attente de clôture" + liste + ". Rechargez la liste.");
    }

    private void envoyerEmail(Preparation p) {
        Parametres boutique = parametres.lire();
        LocalDate date = LocalDate.ofInstant(Instant.now(clock), ZoneId.of(boutique.fuseauHoraire()));
        BonDeCommande bon = BonDeCommande.rediger(
                p.commandeId(),
                date,
                p.fournisseur().nom(),
                p.fournisseur().contact(),
                p.lignes().stream()
                        .map(l -> new BonDeCommande.Ligne(l.pid(), l.designation(), l.quantite()))
                        .toList(),
                p.note(),
                new BonDeCommande.Boutique(
                        boutique.boutiqueNom(),
                        boutique.boutiqueAdresse(),
                        boutique.boutiqueTelephone(),
                        boutique.boutiqueEmail()));
        String nom = boutique.boutiqueNom() == null || boutique.boutiqueNom().isBlank()
                ? "Invento POS"
                : boutique.boutiqueNom();
        envoiEmail.envoyer(p.adresse(), bon.objet(), bon.texte(), nom, boutique.boutiqueEmail());
    }

    private CommandeFournisseurDto lire(long id) {
        return avecLignes(List.of(commandes.commande(id).orElseThrow())).getFirst();
    }

    private List<CommandeFournisseurDto> avecLignes(List<Commande> liste) {
        Map<Long, List<LigneCommandeFournisseurDto>> lignes =
                commandes.lignes(liste.stream().map(Commande::id).toList()).stream()
                        .collect(Collectors.groupingBy(
                                Ligne::commandeId,
                                Collectors.mapping(
                                        l -> new LigneCommandeFournisseurDto(
                                                l.produitId(), l.pid(), l.designation(), l.quantite()),
                                        Collectors.toList())));
        return liste.stream()
                .map(c -> new CommandeFournisseurDto(
                        c.id(),
                        c.fournisseurId(),
                        c.fournisseur(),
                        c.statut(),
                        c.email(),
                        c.note(),
                        c.envoyeePar(),
                        c.envoyeeLe(),
                        c.closePar(),
                        c.closeLe(),
                        lignes.getOrDefault(c.id(), List.of())))
                .toList();
    }

    private Map<Long, List<FournisseurProduitDto>> liens(Collection<Long> produitIds) {
        return fournisseurs.liens(produitIds).stream()
                .collect(Collectors.groupingBy(
                        Lien::produitId,
                        Collectors.mapping(
                                l -> new FournisseurProduitDto(l.fournisseurId(), l.nom(), l.email(), l.principal()),
                                Collectors.toCollection(ArrayList::new))));
    }

    private static ProduitApproDto versDto(ProduitAppro p, Map<Long, List<FournisseurProduitDto>> liens) {
        return new ProduitApproDto(
                p.id(),
                p.pid(),
                p.designation(),
                p.categorie(),
                p.stock(),
                p.stockMin(),
                p.stockMax(),
                p.enCommande(),
                liens.getOrDefault(p.id(), List.of()));
    }

    private static String texte(Integer valeur) {
        return valeur == null ? "—" : valeur.toString();
    }
}
