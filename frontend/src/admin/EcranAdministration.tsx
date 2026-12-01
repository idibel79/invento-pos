import { ACommander } from "../achat/ACommander";
import { Commandes } from "../achat/Commandes";
import { Fournisseurs } from "../achat/Fournisseurs";
import { ProduitsAppro } from "../achat/ProduitsAppro";
import { useUtilisateur } from "../auth/AuthContext";
import { useParametres } from "../caisse/requetes";
import { naviguer, useAdresse } from "../ui/adresse";
import { Clients } from "../client/Clients";
import { MonCompte } from "../tresorerie/MonCompte";
import { useMonCompte } from "../tresorerie/requetes";
import { heure } from "../ui/format";
import { useMaintenant } from "../ui/hooks";
import { IconeInvento } from "../ui/Logo";
import { MenuUtilisateur } from "../vente/MenuUtilisateur";
import { Boutique } from "./Boutique";
import { CaissePrincipale } from "./CaissePrincipale";
import { Caisses } from "./Caisses";
import { CodeSecours } from "./CodeSecours";
import { HistoriqueVentes } from "./HistoriqueVentes";
import { ImportCatalogue } from "./ImportCatalogue";
import { JournalRemises } from "./JournalRemises";
import { type EntreeMenu, RubriqueAvecMenu } from "./RubriqueAvecMenu";
import { Utilisateurs } from "./Utilisateurs";

/** Onglets par métier : ce qui a été vendu, qui doit de l'argent, où il est, les réglages. */
const ONGLETS = {
  ventes: "Ventes",
  clients: "Clients",
  achats: "Achats",
  tresorerie: "Trésorerie",
  parametres: "Paramètres",
} as const;
type Onglet = keyof typeof ONGLETS;

/** L'admin a tous les onglets ; les responsables et caissiers leurs ventes, les clients et leur compte. */
const ONGLETS_ADMIN: Onglet[] = ["ventes", "clients", "achats", "tresorerie", "parametres"];
const ONGLETS_VENDEUR: Onglet[] = ["ventes", "clients", "achats", "tresorerie"];

const VENTES: EntreeMenu[] = [
  { nom: "Journal des ventes", detail: "Ventes validées, jour par jour", ecran: () => <HistoriqueVentes /> },
  { nom: "Remises", detail: "Remises accordées sur les ventes", ecran: () => <JournalRemises /> },
];
/** Caissier et responsable : seulement leurs propres ventes. */
const VENTES_VENDEUR: EntreeMenu[] = [
  { nom: "Mes ventes", detail: "Mes ventes validées, jour par jour", ecran: () => <HistoriqueVentes /> },
  { nom: "Remises", detail: "Remises accordées sur mes ventes", ecran: () => <JournalRemises /> },
];

const ANNUAIRE: EntreeMenu = {
  nom: "Annuaire",
  detail: "Fiches des clients",
  ecran: () => <Clients />,
};
const DETTES: EntreeMenu = {
  nom: "Crédits et dettes",
  detail: "Qui doit combien, encaisser",
  ecran: () => <Clients vue="dettes" />,
};
const VENTES_CLIENTS: EntreeMenu = {
  nom: "Ventes et factures",
  detail: "Factures émises, réimpression",
  ecran: () => <Clients vue="ventes" />,
};
const CLIENTS: EntreeMenu[] = [ANNUAIRE, DETTES, VENTES_CLIENTS];

/** Trésorerie d'un responsable ou d'un caissier : son seul compte (l'admin voit tous les comptes). */
const TRESORERIE_VENDEUR: EntreeMenu[] = [
  { nom: "Mon compte", detail: "Solde dû, versements et ventes", ecran: () => <MonCompte /> },
];

/** Réapprovisionnement : tout utilisateur commande et clôt ; l'admin fixe seuils et fournisseurs. */
const ACHATS_VENDEUR: EntreeMenu[] = [
  { nom: "À commander", detail: "Sous le stock min, par fournisseur", ecran: () => <ACommander /> },
  { nom: "Commandes", detail: "En cours et closes", ecran: () => <Commandes /> },
];
const ACHATS: EntreeMenu[] = [
  ...ACHATS_VENDEUR,
  { nom: "Produits", detail: "Stock min, max et fournisseurs", ecran: () => <ProduitsAppro /> },
  { nom: "Fournisseurs", detail: "Coordonnées pour les commandes", ecran: () => <Fournisseurs /> },
];

const PARAMETRES: EntreeMenu[] = [
  { nom: "Boutique", detail: "Nom, adresse, contact du ticket", ecran: () => <Boutique /> },
  { nom: "Caisses", detail: "Créer, renommer, espèces", ecran: () => <Caisses /> },
  { nom: "Utilisateurs", detail: "Rôles, accès, seuils de remise", ecran: () => <Utilisateurs /> },
  {
    nom: "Import du catalogue de test",
    detail: "Fichier Excel des produits",
    ecran: () => <ImportCatalogue />,
  },
  { nom: "Sécurité", detail: "Code de secours de l'admin", ecran: () => <CodeSecours /> },
];

/** Administration ; le serveur vérifie le rôle sur chaque appel et filtre les journaux hors admin. */
export function EcranAdministration({ onQuitter }: { onQuitter: () => void }) {
  const admin = useUtilisateur().role === "ADMIN";
  const onglets = admin ? ONGLETS_ADMIN : ONGLETS_VENDEUR;
  // L'onglet vient de l'adresse ; sinon un vendeur arrive sur son compte, l'admin sur les ventes.
  const demande = useAdresse()[1];
  const onglet: Onglet = onglets.find((o) => o === demande) ?? (admin ? "ventes" : "tresorerie");
  const setOnglet = (cle: Onglet) => naviguer(["administration", cle]);
  const fuseau = useParametres().data?.fuseauHoraire;
  const maintenant = useMaintenant(30_000);
  const aValider = useMonCompte().data?.aValider.length ?? 0;

  return (
    <div className="ecran-admin">
      <header className="barre-haut">
        <span className="barre-marque">
          <IconeInvento />
          Invento POS
        </span>
        <span className="barre-session">
          <strong>Administration</strong>
          {admin && <span>réservée à l'admin</span>}
        </span>
        <span className="barre-espace" />
        <button type="button" className="barre-bouton" onClick={onQuitter}>
          Retour à la caisse
        </button>
        <span className="barre-heure">{heure(new Date(maintenant).toISOString(), fuseau)}</span>
        <MenuUtilisateur />
      </header>
      <nav className="admin-onglets" aria-label="Administration">
        {onglets.map((cle) => (
          <button
            key={cle}
            type="button"
            className="admin-onglet"
            aria-current={onglet === cle ? "page" : undefined}
            onClick={() => setOnglet(cle)}
          >
            {ONGLETS[cle]}
            {cle === "tresorerie" && aValider > 0 && (
              <span className="pastille-nombre" aria-label={`${aValider} à valider`}>
                {aValider}
              </span>
            )}
          </button>
        ))}
      </nav>
      <main className="admin-corps">
        {onglet === "ventes" && (
          <RubriqueAvecMenu titre="Ventes" onglet="ventes" entrees={admin ? VENTES : VENTES_VENDEUR} />
        )}
        {onglet === "clients" && <RubriqueAvecMenu titre="Clients" onglet="clients" entrees={CLIENTS} />}
        {onglet === "achats" && (
          <RubriqueAvecMenu titre="Achats" onglet="achats" entrees={admin ? ACHATS : ACHATS_VENDEUR} />
        )}
        {onglet === "tresorerie" &&
          (admin ? (
            <CaissePrincipale />
          ) : (
            <RubriqueAvecMenu titre="Trésorerie" onglet="tresorerie" entrees={TRESORERIE_VENDEUR} />
          ))}
        {onglet === "parametres" && (
          <RubriqueAvecMenu titre="Paramètres" onglet="parametres" entrees={PARAMETRES} />
        )}
      </main>
    </div>
  );
}
