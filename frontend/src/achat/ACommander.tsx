import { useState } from "react";
import { messageErreur } from "../api/erreurs";
import { useUtilisateur } from "../auth/AuthContext";
import { Dialogue } from "../ui/Dialogue";
import { telephone } from "../ui/format";
import { ApprovisionnementDialogue } from "./ApprovisionnementDialogue";
import {
  type Fournisseur,
  type ProduitACommander,
  useACommander,
  useAssocier,
  useCommandes,
  useEnvoiEmail,
  useEnvoyerCommande,
  useFournisseurs,
} from "./requetes";

/** Choix fait à l'écran pour un produit : fournisseur, quantité (saisie), inclus ou non dans la commande. */
interface Choix {
  fournisseurId: number | null;
  quantite: string;
  inclus: boolean;
}

/** Fournisseur affiché à gauche, ou la file des produits sans fournisseur. */
type Cle = number | "sans";

interface Groupe {
  fournisseurId: number;
  nom: string;
  produits: ProduitACommander[];
}

function choixParDefaut(p: ProduitACommander): Choix {
  const principal = p.fournisseurs.find((f) => f.principal) ?? p.fournisseurs[0];
  return { fournisseurId: principal?.id ?? null, quantite: String(p.quantiteProposee), inclus: true };
}

function quantiteValide(saisie: string): number | null {
  if (!/^\d{1,6}$/.test(saisie.trim())) return null;
  const q = Number(saisie);
  return q >= 1 ? q : null;
}

function pluriel(n: number, mot: string): string {
  return `${n.toLocaleString("fr-FR")} ${mot}${n > 1 ? "s" : ""}`;
}

/**
 * Achats › À commander, proposition A : les fournisseurs à gauche (nombre de produits, « Sans fournisseur »
 * en dernier), les produits du fournisseur choisi à droite avec le total et l'envoi en pied. Un produit peut
 * passer chez un autre de ses fournisseurs ; les produits sans fournisseur s'associent par lot (admin).
 */
export function ACommander() {
  const admin = useUtilisateur().role === "ADMIN";
  const aCommander = useACommander();
  const fournisseurs = useFournisseurs();
  const enCours = useCommandes("EN_COURS");
  const envoiConfigure = useEnvoiEmail().data?.emailConfigure ?? false;
  const [choix, setChoix] = useState<Record<number, Choix>>({});
  const [recherche, setRecherche] = useState("");
  const [cle, setCle] = useState<Cle | null>(null);
  const [envoi, setEnvoi] = useState<{ groupe: Groupe; parEmail: boolean } | null>(null);
  const [fiche, setFiche] = useState<ProduitACommander | null>(null);

  const tous = aCommander.data ?? [];
  const choixDe = (p: ProduitACommander) => choix[p.id] ?? choixParDefaut(p);
  const changer = (p: ProduitACommander, modif: Partial<Choix>) =>
    setChoix((c) => ({ ...c, [p.id]: { ...choixDe(p), ...modif } }));

  // Recherche sur la désignation, le PID ou le nom du fournisseur choisi.
  const texte = recherche.trim().toLowerCase();
  const groupes: Groupe[] = [];
  const sansFournisseur: ProduitACommander[] = [];
  for (const p of tous) {
    const fournisseurId = choixDe(p).fournisseurId;
    const f = p.fournisseurs.find((o) => o.id === fournisseurId);
    if (
      texte &&
      !p.designation.toLowerCase().includes(texte) &&
      !p.pid.toLowerCase().includes(texte) &&
      !f?.nom.toLowerCase().includes(texte)
    ) {
      continue;
    }
    if (!f) {
      sansFournisseur.push(p);
      continue;
    }
    let groupe = groupes.find((g) => g.fournisseurId === f.id);
    if (!groupe) {
      groupe = { fournisseurId: f.id, nom: f.nom, produits: [] };
      groupes.push(groupe);
    }
    groupe.produits.push(p);
  }
  groupes.sort((a, b) => a.nom.localeCompare(b.nom, "fr"));

  const choisi: Cle | null =
    cle === "sans" || groupes.some((g) => g.fournisseurId === cle)
      ? cle
      : (groupes[0]?.fournisseurId ?? (sansFournisseur.length > 0 ? "sans" : null));
  const groupe = groupes.find((g) => g.fournisseurId === choisi);
  const detail = (id: number) => fournisseurs.data?.find((f) => f.id === id);
  const commandesEnCours = enCours.data ?? [];
  const dejaCommandes = commandesEnCours.reduce((s, c) => s + c.lignes.length, 0);

  return (
    <section className="admin-section achats-ecran achats-a">
      <div className="clients-tete">
        <h1 className="admin-titre">
          À commander{" "}
          <span className="texte-secondaire clients-resume">
            · {pluriel(tous.length, "produit")} au stock min ou en dessous
          </span>
        </h1>
      </div>
      {aCommander.isError && (
        <p className="alerte alerte-danger" role="alert">
          {messageErreur(aCommander.error)}
        </p>
      )}
      {aCommander.isPending && <p className="vide">Chargement…</p>}
      {aCommander.isSuccess && tous.length === 0 && (
        <p className="vide achats-vide">
          Rien à commander. Un produit apparaît ici quand son stock descend à son stock min
          {admin ? " (fixé dans Achats › Produits ou par l'import)" : ""} ; déjà commandé, il attend la
          clôture de sa commande.
        </p>
      )}
      {tous.length > 0 && (
        <div className="achats-a-corps">
          <div className="achats-a-gauche">
            <input
              type="search"
              className="clients-recherche achats-a-recherche"
              aria-label="Rechercher un fournisseur ou un produit"
              placeholder="Fournisseur ou produit…"
              value={recherche}
              onChange={(e) => setRecherche(e.target.value)}
            />
            <nav className="achats-a-liste" aria-label="Fournisseurs">
              {groupes.map((g) => {
                const f = detail(g.fournisseurId);
                return (
                  <button
                    key={g.fournisseurId}
                    type="button"
                    className="achats-a-fournisseur"
                    aria-current={choisi === g.fournisseurId ? "true" : undefined}
                    onClick={() => setCle(g.fournisseurId)}
                  >
                    <span className="achats-a-fournisseur-texte">
                      <span className="achats-a-fournisseur-nom">{g.nom}</span>
                      <span className="achats-a-fournisseur-detail">
                        {f?.email ? "Bon par email" : "Par téléphone"}
                      </span>
                    </span>
                    <span className="chiffres achats-a-nombre">{g.produits.length}</span>
                  </button>
                );
              })}
              {sansFournisseur.length > 0 && (
                <button
                  type="button"
                  className="achats-a-fournisseur achats-a-sans"
                  aria-current={choisi === "sans" ? "true" : undefined}
                  onClick={() => setCle("sans")}
                >
                  <span className="achats-a-fournisseur-texte">
                    <span className="achats-a-fournisseur-nom">Sans fournisseur</span>
                    <span className="achats-a-fournisseur-detail">À associer avant de commander</span>
                  </span>
                  <span className="chiffres achats-a-nombre">
                    {sansFournisseur.length.toLocaleString("fr-FR")}
                  </span>
                </button>
              )}
              {groupes.length === 0 && sansFournisseur.length === 0 && (
                <p className="vide">Aucun fournisseur ni produit ne correspond.</p>
              )}
            </nav>
            {dejaCommandes > 0 && (
              <p className="texte-secondaire achats-a-note">
                Déjà commandés : {pluriel(dejaCommandes, "produit")}, dans{" "}
                {pluriel(commandesEnCours.length, "commande")} en cours.
              </p>
            )}
          </div>
          {groupe && (
            <PanneauFournisseur
              groupe={groupe}
              fournisseur={detail(groupe.fournisseurId)}
              envoiConfigure={envoiConfigure}
              admin={admin}
              choixDe={choixDe}
              changer={changer}
              onFiche={setFiche}
              onEnvoyer={(parEmail) => setEnvoi({ groupe, parEmail })}
            />
          )}
          {choisi === "sans" && (
            <PanneauSansFournisseur
              produits={sansFournisseur}
              fournisseurs={fournisseurs.data ?? []}
              admin={admin}
              onFiche={setFiche}
            />
          )}
        </div>
      )}
      {envoi && (
        <EnvoiDialogue
          fournisseurId={envoi.groupe.fournisseurId}
          envoiConfigure={envoiConfigure}
          parEmailInitial={envoi.parEmail}
          nom={envoi.groupe.nom}
          email={detail(envoi.groupe.fournisseurId)?.email ?? null}
          lignes={envoi.groupe.produits
            .filter((p) => choixDe(p).inclus)
            .map((p) => ({ produit: p, quantite: quantiteValide(choixDe(p).quantite) ?? 1 }))}
          onFermer={() => setEnvoi(null)}
          onEnvoye={(ids) => {
            setEnvoi(null);
            setChoix((c) =>
              Object.fromEntries(Object.entries(c).filter(([id]) => !ids.includes(Number(id)))),
            );
          }}
        />
      )}
      {fiche && <ApprovisionnementDialogue produit={fiche} onFermer={() => setFiche(null)} />}
    </section>
  );
}

/** Produits d'un fournisseur : quantités, choix d'un autre fournisseur, total et envoi en pied. */
function PanneauFournisseur({
  groupe,
  fournisseur,
  envoiConfigure,
  admin,
  choixDe,
  changer,
  onFiche,
  onEnvoyer,
}: {
  groupe: Groupe;
  fournisseur: Fournisseur | undefined;
  envoiConfigure: boolean;
  admin: boolean;
  choixDe: (p: ProduitACommander) => Choix;
  changer: (p: ProduitACommander, modif: Partial<Choix>) => void;
  onFiche: (p: ProduitACommander) => void;
  onEnvoyer: (parEmail: boolean) => void;
}) {
  const inclus = groupe.produits.filter((p) => choixDe(p).inclus);
  const invalides = inclus.filter((p) => quantiteValide(choixDe(p).quantite) === null);
  const unites = inclus.reduce((s, p) => s + (quantiteValide(choixDe(p).quantite) ?? 0), 0);
  const decoches = groupe.produits.length - inclus.length;
  const tousInclus = decoches === 0;
  const coordonnees = [
    fournisseur?.email,
    fournisseur?.telephone && telephone(fournisseur.telephone),
    fournisseur?.contact,
  ].filter(Boolean);
  const bloque = inclus.length === 0 || invalides.length > 0;
  const raisonEmail = !fournisseur?.email
    ? "Ce fournisseur n'a pas d'email"
    : !envoiConfigure
      ? "Envoi d'email non configuré sur le serveur"
      : undefined;

  return (
    <section className="achats-a-panneau" aria-label={groupe.nom}>
      <header className="achats-a-panneau-tete">
        <h2 className="achats-groupe-nom">{groupe.nom}</h2>
        <span className="texte-secondaire">
          {coordonnees.length > 0 ? coordonnees.join(" · ") : "Aucune coordonnée"}
        </span>
      </header>
      <div className="achats-a-defile">
        <div className="achats-tableau" role="table" aria-label={`Produits à commander chez ${groupe.nom}`}>
          <div className="achats-ligne clients-entete" role="row">
            <span role="columnheader">
              <input
                type="checkbox"
                aria-label="Tout inclure"
                checked={tousInclus}
                onChange={(e) => groupe.produits.forEach((p) => changer(p, { inclus: e.target.checked }))}
              />
            </span>
            <span role="columnheader">Produit</span>
            <span role="columnheader" className="a-droite">
              Stock
            </span>
            <span role="columnheader" className="a-droite">
              Min / Max
            </span>
            <span role="columnheader" className="a-droite">
              Quantité
            </span>
            <span role="columnheader">Fournisseur</span>
          </div>
          {groupe.produits.map((p) => {
            const c = choixDe(p);
            const quantiteOk = quantiteValide(c.quantite) !== null;
            return (
              <div key={p.id} role="row" className={`achats-ligne${c.inclus ? "" : " inactive"}`}>
                <span role="cell">
                  <input
                    type="checkbox"
                    aria-label={`Inclure ${p.designation}`}
                    checked={c.inclus}
                    onChange={(e) => changer(p, { inclus: e.target.checked })}
                  />
                </span>
                <span role="cell" className="achats-produit">
                  <NomProduit produit={p} admin={admin} onFiche={onFiche} />
                  <span className="texte-secondaire achats-pid">{p.pid}</span>
                </span>
                <span role="cell" className={`a-droite chiffres${p.stock <= 0 ? " texte-dette" : ""}`}>
                  {p.stock}
                </span>
                <span role="cell" className="a-droite chiffres texte-secondaire">
                  {p.stockMin} / {p.stockMax ?? "—"}
                </span>
                <span role="cell" className="a-droite">
                  <input
                    className={`achats-quantite${quantiteOk ? "" : " champ-invalide"}`}
                    inputMode="numeric"
                    aria-label={`Quantité de ${p.designation}`}
                    aria-invalid={!quantiteOk}
                    value={c.quantite}
                    disabled={!c.inclus}
                    onChange={(e) => changer(p, { quantite: e.target.value })}
                  />
                </span>
                <span role="cell">
                  {p.fournisseurs.length > 1 ? (
                    <select
                      className="achats-choix"
                      aria-label={`Fournisseur de ${p.designation}`}
                      value={c.fournisseurId ?? ""}
                      onChange={(e) => changer(p, { fournisseurId: Number(e.target.value) })}
                    >
                      {p.fournisseurs.map((f) => (
                        <option key={f.id} value={f.id}>
                          {f.nom}
                          {f.principal ? " (principal)" : ""}
                        </option>
                      ))}
                    </select>
                  ) : (
                    <span className="texte-secondaire">{p.fournisseurs[0]?.nom ?? groupe.nom}</span>
                  )}
                </span>
              </div>
            );
          })}
        </div>
      </div>
      <footer className="achats-a-pied">
        <span className="achats-a-total">
          <strong>{pluriel(inclus.length, "produit")}</strong> · {pluriel(unites, "unité")}
          {decoches > 0 && ` · ${pluriel(decoches, "décoché")}`}
          {invalides.length > 0 && <span className="texte-dette"> · quantité à corriger</span>}
          {raisonEmail && <span className="achats-a-raison">{raisonEmail} : commande sans email.</span>}
        </span>
        <button
          type="button"
          className="bouton bouton-contour"
          disabled={bloque}
          onClick={() => onEnvoyer(false)}
        >
          Enregistrer sans email
        </button>
        <button
          type="button"
          className="bouton bouton-plein"
          disabled={bloque || raisonEmail !== undefined}
          title={raisonEmail}
          onClick={() => onEnvoyer(true)}
        >
          Envoyer le bon à {groupe.nom}
        </button>
      </footer>
    </section>
  );
}

/**
 * Produits sans fournisseur : filtrés par catégorie, cochés par lot puis associés à un fournisseur, qui
 * devient leur principal (admin). Ils rejoignent alors ce fournisseur à gauche.
 */
function PanneauSansFournisseur({
  produits,
  fournisseurs,
  admin,
  onFiche,
}: {
  produits: ProduitACommander[];
  fournisseurs: Fournisseur[];
  admin: boolean;
  onFiche: (p: ProduitACommander) => void;
}) {
  const associer = useAssocier();
  const [categorie, setCategorie] = useState("");
  const [coches, setCoches] = useState<Set<number>>(new Set());
  const [cible, setCible] = useState("");
  const [associes, setAssocies] = useState<{ nombre: number; nom: string } | null>(null);

  const categories = [...new Set(produits.map((p) => p.categorie))].sort((a, b) => a.localeCompare(b, "fr"));
  const visibles = categorie ? produits.filter((p) => p.categorie === categorie) : produits;
  const cochesVisibles = visibles.filter((p) => coches.has(p.id));
  const tousCoches = visibles.length > 0 && cochesVisibles.length === visibles.length;
  const fournisseurCible = fournisseurs.find((f) => String(f.id) === cible);

  const basculer = (id: number, coche: boolean) =>
    setCoches((c) => {
      const suivant = new Set(c);
      if (coche) suivant.add(id);
      else suivant.delete(id);
      return suivant;
    });

  const valider = () => {
    if (!fournisseurCible) return;
    const ids = cochesVisibles.map((p) => p.id);
    associer.mutate(
      { fournisseurId: fournisseurCible.id, produitIds: ids },
      {
        onSuccess: ({ produits: nombre }) => {
          setCoches(new Set());
          setAssocies({ nombre, nom: fournisseurCible.nom });
        },
      },
    );
  };

  return (
    <section className="achats-a-panneau" aria-label="Sans fournisseur">
      <header className="achats-a-panneau-tete achats-a-panneau-sans">
        <div>
          <h2 className="achats-groupe-nom">Sans fournisseur</h2>
          <span className="texte-secondaire">
            {admin
              ? "Cochez des produits (ou toute une catégorie), puis associez-les à un fournisseur pour les commander."
              : "Ces produits n'ont pas de fournisseur : seul l'admin peut les associer."}
          </span>
        </div>
        <label className="achats-a-filtre">
          Catégorie
          <select value={categorie} onChange={(e) => setCategorie(e.target.value)}>
            <option value="">Toutes ({produits.length.toLocaleString("fr-FR")})</option>
            {categories.map((c) => (
              <option key={c} value={c}>
                {c} ({produits.filter((p) => p.categorie === c).length})
              </option>
            ))}
          </select>
        </label>
      </header>
      {associes && (
        <p className="alerte alerte-succes achats-a-message" role="status">
          {pluriel(associes.nombre, "produit")} associé{associes.nombre > 1 ? "s" : ""} à {associes.nom} : ils
          sont maintenant dans sa liste à gauche.
        </p>
      )}
      <div className="achats-a-defile">
        <div className="achats-tableau" role="table" aria-label="Produits sans fournisseur">
          <div className="achats-sans-ligne clients-entete" role="row">
            <span role="columnheader">
              {admin && (
                <input
                  type="checkbox"
                  aria-label="Tout cocher"
                  checked={tousCoches}
                  onChange={(e) => visibles.forEach((p) => basculer(p.id, e.target.checked))}
                />
              )}
            </span>
            <span role="columnheader">Produit</span>
            <span role="columnheader">Catégorie</span>
            <span role="columnheader" className="a-droite">
              Stock
            </span>
            <span role="columnheader" className="a-droite">
              Min / Max
            </span>
          </div>
          {visibles.map((p) => (
            <div key={p.id} role="row" className="achats-sans-ligne">
              <span role="cell">
                {admin && (
                  <input
                    type="checkbox"
                    aria-label={`Cocher ${p.designation}`}
                    checked={coches.has(p.id)}
                    onChange={(e) => basculer(p.id, e.target.checked)}
                  />
                )}
              </span>
              <span role="cell" className="achats-produit">
                <NomProduit produit={p} admin={admin} onFiche={onFiche} />
                <span className="texte-secondaire achats-pid">{p.pid}</span>
              </span>
              <span role="cell" className="texte-secondaire clients-note">
                {p.categorie}
              </span>
              <span role="cell" className={`a-droite chiffres${p.stock <= 0 ? " texte-dette" : ""}`}>
                {p.stock}
              </span>
              <span role="cell" className="a-droite chiffres texte-secondaire">
                {p.stockMin} / {p.stockMax ?? "—"}
              </span>
            </div>
          ))}
        </div>
      </div>
      {admin && (
        <footer className="achats-a-pied">
          <span className="achats-a-total">
            <strong>{pluriel(cochesVisibles.length, "produit")}</strong> coché
            {cochesVisibles.length > 1 ? "s" : ""}
          </span>
          {associer.isError && (
            <span className="texte-dette" role="alert">
              {messageErreur(associer.error)}
            </span>
          )}
          <label className="achats-a-filtre">
            Associer à
            <select value={cible} onChange={(e) => setCible(e.target.value)}>
              <option value="">Choisir un fournisseur…</option>
              {fournisseurs.map((f) => (
                <option key={f.id} value={f.id}>
                  {f.nom}
                </option>
              ))}
            </select>
          </label>
          <button
            type="button"
            className="bouton bouton-plein"
            disabled={cochesVisibles.length === 0 || !fournisseurCible || associer.isPending}
            onClick={valider}
          >
            Associer
          </button>
        </footer>
      )}
      {admin && fournisseurs.length === 0 && (
        <p className="texte-secondaire achats-a-message">
          Aucun fournisseur : ajoutez-les d'abord dans Achats › Fournisseurs.
        </p>
      )}
    </section>
  );
}

/** Désignation ; l'admin l'ouvre pour régler stock min, max et fournisseurs. */
function NomProduit({
  produit,
  admin,
  onFiche,
}: {
  produit: ProduitACommander;
  admin: boolean;
  onFiche: (p: ProduitACommander) => void;
}) {
  return admin ? (
    <button
      type="button"
      className="lien-nom"
      title="Stock min, max et fournisseurs"
      onClick={() => onFiche(produit)}
    >
      {produit.designation}
    </button>
  ) : (
    <span className="lien-nom">{produit.designation}</span>
  );
}

/**
 * Récapitulatif avant envoi : le bon part par email (adresse modifiable) ou la commande, déjà passée
 * par téléphone, est seulement enregistrée.
 */
function EnvoiDialogue({
  fournisseurId,
  envoiConfigure,
  parEmailInitial,
  nom,
  email,
  lignes,
  onFermer,
  onEnvoye,
}: {
  fournisseurId: number;
  envoiConfigure: boolean;
  parEmailInitial: boolean;
  nom: string;
  email: string | null;
  lignes: { produit: ProduitACommander; quantite: number }[];
  onFermer: () => void;
  onEnvoye: (produitIds: number[]) => void;
}) {
  const envoyer = useEnvoyerCommande();
  const [parEmail, setParEmail] = useState(parEmailInitial && envoiConfigure && email !== null);
  const [adresse, setAdresse] = useState(email ?? "");
  const [note, setNote] = useState("");
  const [envoyee, setEnvoyee] = useState<{ numero: number; email: string | null } | null>(null);
  const unites = lignes.reduce((s, l) => s + l.quantite, 0);

  if (envoyee) {
    return (
      <Dialogue titre={`Commande n° ${envoyee.numero} enregistrée`} onFermer={onFermer}>
        <div className="formulaire">
          <p>
            {envoyee.email
              ? `Le bon de commande est parti à ${envoyee.email}.`
              : `La commande à ${nom} est enregistrée sans email.`}{" "}
            Ses produits quittent la liste « À commander » jusqu'à la clôture de la commande (Achats ›
            Commandes).
          </p>
          <div className="rangee-boutons">
            <button
              type="button"
              className="bouton bouton-plein"
              onClick={() => onEnvoye(lignes.map((l) => l.produit.id))}
            >
              Fermer
            </button>
          </div>
        </div>
      </Dialogue>
    );
  }

  const valider = () =>
    envoyer.mutate(
      {
        fournisseurId,
        email: parEmail,
        adresse: parEmail ? adresse.trim() || undefined : undefined,
        note: note.trim() || undefined,
        lignes: lignes.map((l) => ({ produitId: l.produit.id, quantite: l.quantite })),
      },
      { onSuccess: (c) => setEnvoyee({ numero: c.id, email: c.email ?? null }) },
    );

  return (
    <Dialogue
      titre={`Commander chez ${nom}`}
      sousTitre={`${lignes.length} produit${lignes.length > 1 ? "s" : ""}, ${unites} unité${unites > 1 ? "s" : ""}`}
      onFermer={onFermer}
      largeur={560}
    >
      <div className="formulaire">
        <ul className="achats-recap">
          {lignes.map((l) => (
            <li key={l.produit.id}>
              <span className="chiffres achats-recap-quantite">{l.quantite} ×</span>
              <span>{l.produit.designation}</span>
            </li>
          ))}
        </ul>
        <div className="choix-type" role="group" aria-label="Mode de commande">
          <button
            type="button"
            aria-pressed={parEmail}
            disabled={!envoiConfigure}
            title={envoiConfigure ? undefined : "Envoi d'email non configuré sur le serveur"}
            onClick={() => setParEmail(true)}
          >
            Envoyer le bon par email
          </button>
          <button type="button" aria-pressed={!parEmail} onClick={() => setParEmail(false)}>
            Déjà commandé (téléphone)
          </button>
        </div>
        {!envoiConfigure && (
          <p className="texte-secondaire">
            L'envoi d'email n'est pas encore configuré sur le serveur : la commande est seulement enregistrée.
          </p>
        )}
        {parEmail && (
          <label className="champ">
            <span className="libelle">Adresse du fournisseur</span>
            <input
              type="email"
              inputMode="email"
              autoComplete="off"
              placeholder="commandes@fournisseur.ma"
              value={adresse}
              onChange={(e) => setAdresse(e.target.value)}
            />
          </label>
        )}
        <label className="champ">
          <span className="libelle">Note sur le bon (facultatif)</span>
          <input
            maxLength={300}
            placeholder="Ex. livraison avant vendredi"
            value={note}
            onChange={(e) => setNote(e.target.value)}
          />
        </label>
        {envoyer.isError && (
          <p className="alerte alerte-danger" role="alert">
            {messageErreur(envoyer.error)}
          </p>
        )}
        <div className="rangee-boutons">
          <button type="button" className="bouton bouton-contour" onClick={onFermer}>
            Annuler
          </button>
          <button
            type="button"
            className="bouton bouton-plein"
            disabled={envoyer.isPending || (parEmail && !adresse.trim())}
            onClick={valider}
          >
            {envoyer.isPending ? "Envoi…" : parEmail ? "Envoyer la commande" : "Enregistrer la commande"}
          </button>
        </div>
      </div>
    </Dialogue>
  );
}
