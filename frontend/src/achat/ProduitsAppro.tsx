import { useState } from "react";
import { messageErreur } from "../api/erreurs";
import { ApprovisionnementDialogue } from "./ApprovisionnementDialogue";
import { type ProduitAppro, useProduitsAppro } from "./requetes";

/**
 * Achats › Produits (admin) : stock min, stock max et fournisseurs de chaque produit actif. Un clic
 * ouvre la fiche d'approvisionnement ; l'import Excel remplit aussi les seuils (colonnes Stock min /
 * Stock max).
 */
export function ProduitsAppro() {
  const [recherche, setRecherche] = useState("");
  const [page, setPage] = useState(0);
  const produits = useProduitsAppro(recherche, page);
  const [fiche, setFiche] = useState<ProduitAppro | null>(null);
  const donnees = produits.data;
  const liste = donnees?.contenu ?? [];

  return (
    <section className="admin-section achats-ecran">
      <div className="clients-tete">
        <h1 className="admin-titre">
          Produits{" "}
          {donnees && (
            <span className="texte-secondaire clients-resume">
              · {donnees.totalElements} actif{donnees.totalElements > 1 ? "s" : ""}
            </span>
          )}
        </h1>
        <input
          type="search"
          className="clients-recherche"
          aria-label="Rechercher un produit"
          placeholder="Désignation ou PID…"
          value={recherche}
          onChange={(e) => {
            setRecherche(e.target.value);
            setPage(0);
          }}
        />
      </div>
      {produits.isError && (
        <p className="alerte alerte-danger" role="alert">
          {messageErreur(produits.error)}
        </p>
      )}
      <div className="clients-tableau" role="table" aria-label="Produits">
        <div className="achats-produits-ligne clients-entete" role="row">
          <span role="columnheader">Produit</span>
          <span role="columnheader" className="a-droite">
            Stock
          </span>
          <span role="columnheader" className="a-droite">
            Min
          </span>
          <span role="columnheader" className="a-droite">
            Max
          </span>
          <span role="columnheader">Fournisseurs</span>
        </div>
        {produits.isPending && <p className="vide">Chargement…</p>}
        {produits.isSuccess && liste.length === 0 && <p className="vide">Aucun produit ne correspond.</p>}
        {liste.map((p) => {
          const aCommander = p.stockMin != null && p.stock <= p.stockMin;
          return (
            <div
              key={p.id}
              role="row"
              className="achats-produits-ligne cliquable"
              title="Stock min, max et fournisseurs"
              onClick={() => setFiche(p)}
            >
              <span role="cell" className="achats-produit">
                <button
                  type="button"
                  className="lien-nom"
                  onClick={(e) => {
                    e.stopPropagation();
                    setFiche(p);
                  }}
                >
                  {p.designation}
                </button>
                <span className="texte-secondaire achats-pid">{p.pid}</span>
                {p.enCommande ? (
                  <span className="statut statut-info">Commandé</span>
                ) : (
                  aCommander && <span className="statut statut-attention">À commander</span>
                )}
              </span>
              <span role="cell" className={`a-droite chiffres${p.stock <= 0 ? " texte-dette" : ""}`}>
                {p.stock}
              </span>
              <span role="cell" className="a-droite chiffres">
                {p.stockMin ?? <span className="texte-secondaire">—</span>}
              </span>
              <span role="cell" className="a-droite chiffres">
                {p.stockMax ?? <span className="texte-secondaire">—</span>}
              </span>
              <span role="cell" className="texte-secondaire clients-note">
                {
                  p.fournisseurs.length === 0
                    ? "—"
                    : p.fournisseurs.map((f) => f.nom).join(", ") /* le principal en tête */
                }
              </span>
            </div>
          );
        })}
      </div>
      {donnees && donnees.totalPages > 1 && (
        <div className="achats-pages">
          <button
            type="button"
            className="bouton bouton-contour bouton-petit"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
          >
            Précédents
          </button>
          <span className="texte-secondaire">
            Page {page + 1} / {donnees.totalPages}
          </span>
          <button
            type="button"
            className="bouton bouton-contour bouton-petit"
            disabled={page + 1 >= donnees.totalPages}
            onClick={() => setPage((p) => p + 1)}
          >
            Suivants
          </button>
        </div>
      )}
      {fiche && <ApprovisionnementDialogue produit={fiche} onFermer={() => setFiche(null)} />}
    </section>
  );
}
