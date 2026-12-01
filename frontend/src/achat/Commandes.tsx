import { useState } from "react";
import { messageErreur } from "../api/erreurs";
import { useParametres } from "../caisse/requetes";
import { dateHeure } from "../ui/format";
import { useMaintenant } from "../ui/hooks";
import { type Commande, type StatutCommande, useClore, useCommandes } from "./requetes";

const STATUTS: Record<StatutCommande, [string, string]> = {
  EN_COURS: ["En cours", "statut-attention"],
  RECUE: ["Reçue", "statut-ok"],
  ANNULEE: ["Annulée", "statut-gris"],
};

const FILTRES: [StatutCommande | null, string][] = [
  ["EN_COURS", "En cours"],
  ["RECUE", "Reçues"],
  ["ANNULEE", "Annulées"],
  [null, "Toutes"],
];

const PERIODES = [
  ["tout", "Toute la période", Infinity],
  ["30", "30 derniers jours", 30],
  ["90", "3 derniers mois", 90],
] as const;
type Periode = (typeof PERIODES)[number][0];

/** Une commande en cours depuis ce nombre de jours est signalée en orange. */
const JOURS_ALERTE = 5;
const JOUR_MS = 86_400_000;

function jours(iso: string, maintenant: number): number {
  return Math.max(0, Math.floor((maintenant - Date.parse(iso)) / JOUR_MS));
}

function depuis(nombre: number): string {
  return nombre === 0 ? "aujourd'hui" : nombre === 1 ? "hier" : `il y a ${nombre} j`;
}

function unites(c: Commande): number {
  return c.lignes.reduce((s, l) => s + l.quantite, 0);
}

/**
 * Achats › Commandes, proposition A : tableau compact filtrable, la commande choisie détaillée à droite avec
 * « Marchandise reçue » et « Non reçue ». La marchandise n'est pas réceptionnée ici : le stock arrive de
 * l'inventaire de l'app Invento, clore libère seulement les produits pour une nouvelle commande.
 */
export function Commandes() {
  const [statut, setStatut] = useState<StatutCommande | null>("EN_COURS");
  const [recherche, setRecherche] = useState("");
  const [fournisseur, setFournisseur] = useState("");
  const [periode, setPeriode] = useState<Periode>("tout");
  const [choisie, setChoisie] = useState<number | null>(null);
  const commandes = useCommandes(statut ?? undefined);
  const enCours = useCommandes("EN_COURS").data ?? [];
  const fuseau = useParametres().data?.fuseauHoraire;
  const maintenant = useMaintenant(60_000);

  const toutes = commandes.data ?? [];
  const fournisseurs = [...new Map(toutes.map((c) => [c.fournisseurId, c.fournisseur])).entries()].sort(
    (a, b) => a[1].localeCompare(b[1], "fr"),
  );
  const texte = recherche.trim().toLowerCase();
  const limiteJours = PERIODES.find(([v]) => v === periode)?.[2] ?? Infinity;
  const liste = toutes.filter(
    (c) =>
      (!fournisseur || String(c.fournisseurId) === fournisseur) &&
      jours(c.envoyeeLe, maintenant) < limiteJours &&
      (!texte ||
        String(c.id) === texte.replace(/^n°\s*/, "") ||
        c.lignes.some((l) => l.designation.toLowerCase().includes(texte) || l.pid.toLowerCase() === texte)),
  );
  const commande = liste.find((c) => c.id === choisie) ?? liste[0];
  const enRetard = enCours.filter((c) => jours(c.envoyeeLe, maintenant) >= JOURS_ALERTE).length;

  return (
    <section className="admin-section achats-ecran achats-a">
      <div className="clients-tete">
        <h1 className="admin-titre">
          Commandes{" "}
          <span className="texte-secondaire clients-resume">
            · {enCours.length} en cours
            {enRetard > 0 && `, dont ${enRetard} depuis ${JOURS_ALERTE} jours ou plus`}
          </span>
        </h1>
      </div>
      <div className="commandes-filtres">
        <div className="clients-filtres" role="group" aria-label="Statut">
          {FILTRES.map(([valeur, libelle]) => (
            <button
              key={libelle}
              type="button"
              className="pastille-filtre"
              aria-pressed={statut === valeur}
              onClick={() => {
                setStatut(valeur);
                setChoisie(null);
              }}
            >
              {libelle}
              {valeur === "EN_COURS" && ` · ${enCours.length}`}
            </button>
          ))}
        </div>
        <span className="barre-espace" />
        <input
          type="search"
          className="clients-recherche"
          aria-label="Rechercher une commande par numéro ou produit"
          placeholder="N° ou produit…"
          value={recherche}
          onChange={(e) => setRecherche(e.target.value)}
        />
        <label className="achats-a-filtre">
          Fournisseur
          <select value={fournisseur} onChange={(e) => setFournisseur(e.target.value)}>
            <option value="">Tous</option>
            {fournisseurs.map(([id, nom]) => (
              <option key={id} value={id}>
                {nom}
              </option>
            ))}
          </select>
        </label>
        <label className="achats-a-filtre">
          Période
          <select value={periode} onChange={(e) => setPeriode(e.target.value as Periode)}>
            {PERIODES.map(([valeur, libelle]) => (
              <option key={valeur} value={valeur}>
                {libelle}
              </option>
            ))}
          </select>
        </label>
      </div>
      {commandes.isError && (
        <p className="alerte alerte-danger" role="alert">
          {messageErreur(commandes.error)}
        </p>
      )}
      {commandes.isPending && <p className="vide">Chargement…</p>}
      {commandes.isSuccess && liste.length === 0 && (
        <p className="vide achats-vide">
          {toutes.length === 0 && statut === "EN_COURS"
            ? "Aucune commande en cours. Elles partent de la liste « À commander »."
            : "Aucune commande ne correspond."}
        </p>
      )}
      {commande && (
        <div className="achats-a-corps">
          <nav className="commandes-tableau" aria-label="Commandes">
            <div className="commandes-ligne clients-entete" aria-hidden="true">
              <span>N°</span>
              <span>Fournisseur</span>
              <span>Envoyée</span>
              <span className="a-droite">Produits</span>
              <span className="a-droite">Unités</span>
              <span>Depuis</span>
              <span>Statut</span>
            </div>
            {liste.map((c) => {
              const age = jours(c.envoyeeLe, maintenant);
              const [libelle, classe] = STATUTS[c.statut];
              return (
                <button
                  key={c.id}
                  type="button"
                  className="commandes-ligne"
                  aria-label={`Commande n° ${c.id}, ${c.fournisseur}, ${libelle.toLowerCase()}, envoyée ${depuis(age)}, ${c.lignes.length} produits`}
                  aria-current={c.id === commande.id ? "true" : undefined}
                  onClick={() => setChoisie(c.id)}
                >
                  <span className="commandes-numero">{c.id}</span>
                  <span className="commandes-fournisseur">
                    <span className="lien-nom">{c.fournisseur}</span>
                    <span className="texte-secondaire">
                      {c.email ? "Bon par email" : "Par téléphone"} · {c.envoyeePar}
                    </span>
                  </span>
                  <span className="texte-secondaire">{dateHeure(c.envoyeeLe, fuseau)}</span>
                  <span className="a-droite chiffres">{c.lignes.length}</span>
                  <span className="a-droite chiffres">{unites(c)}</span>
                  <span
                    className={
                      c.statut === "EN_COURS" && age >= JOURS_ALERTE ? "commandes-retard" : "texte-secondaire"
                    }
                  >
                    {depuis(age)}
                  </span>
                  <span>
                    <span className={`statut ${classe}`}>{libelle}</span>
                  </span>
                </button>
              );
            })}
          </nav>
          <DetailCommande key={commande.id} commande={commande} fuseau={fuseau} />
        </div>
      )}
    </section>
  );
}

/** Détail de la commande choisie ; une commande en cours se clôt d'un clic, reçue ou non. */
function DetailCommande({ commande: c, fuseau }: { commande: Commande; fuseau: string | undefined }) {
  const clore = useClore();
  const [libelle, classe] = STATUTS[c.statut];
  const total = unites(c);

  return (
    <section className="achats-a-panneau commandes-detail" aria-label={`Commande n° ${c.id}`}>
      <header className="achats-a-panneau-tete">
        <h2 className="achats-groupe-nom">
          N° {c.id} · {c.fournisseur} <span className={`statut ${classe}`}>{libelle}</span>
        </h2>
        <span className="texte-secondaire">
          Envoyée le {dateHeure(c.envoyeeLe, fuseau)} par {c.envoyeePar}
        </span>
        <span className="texte-secondaire">
          {c.email ? `Bon par email à ${c.email}` : "Commandée sans email (téléphone)"}
        </span>
        {c.closeLe && (
          <span className="texte-secondaire">
            {c.statut === "RECUE" ? "Reçue" : "Annulée"} le {dateHeure(c.closeLe, fuseau)} par{" "}
            {c.closePar ?? "—"}
          </span>
        )}
        {c.note && <span>Note : {c.note}</span>}
      </header>
      <div className="achats-a-defile commandes-detail-lignes">
        <div className="commandes-produit clients-entete">
          <span className="a-droite">Qté</span>
          <span>Produit</span>
        </div>
        {c.lignes.map((l) => (
          <div key={l.produitId} className="commandes-produit">
            <strong className="a-droite chiffres">{l.quantite}</strong>
            <span>
              <span className="lien-nom">{l.designation}</span>{" "}
              <span className="texte-secondaire achats-pid">{l.pid}</span>
            </span>
          </div>
        ))}
        <p className="texte-secondaire commandes-total">
          {c.lignes.length} produit{c.lignes.length > 1 ? "s" : ""} · {total} unité{total > 1 ? "s" : ""}
        </p>
      </div>
      {c.statut === "EN_COURS" && (
        <footer className="achats-a-pied commandes-pied">
          <span className="texte-secondaire commandes-explication">
            Le stock arrivera par l'inventaire Invento. Clore libère les produits pour une nouvelle commande.
          </span>
          {clore.isError && (
            <span className="texte-dette" role="alert">
              {messageErreur(clore.error)}
            </span>
          )}
          <button
            type="button"
            className="bouton bouton-contour"
            disabled={clore.isPending}
            onClick={() => clore.mutate({ id: c.id, statut: "ANNULEE" })}
          >
            Non reçue (annulée)
          </button>
          <button
            type="button"
            className="bouton bouton-plein"
            disabled={clore.isPending}
            onClick={() => clore.mutate({ id: c.id, statut: "RECUE" })}
          >
            Marchandise reçue
          </button>
        </footer>
      )}
    </section>
  );
}
