-- Versement de la caisse principale à un caissier : l'admin choisit à l'envoi s'il va dans le tiroir de la
-- caisse ouverte du caissier (virement caisse, session de réception connue dès l'envoi) ou sur son compte
-- (virement compte). Les versements passés gardent false.
alter table versement
    add column vers_tiroir boolean not null default false,
    add constraint ck_versement_vers_tiroir check (not vers_tiroir or session_reception_id is not null);

create index ix_versement_tiroir_en_transit on versement (session_reception_id)
    where vers_tiroir and statut = 'EN_TRANSIT';
