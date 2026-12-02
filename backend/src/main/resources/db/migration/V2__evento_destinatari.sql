-- Destinatari dell'evento: tutti i membri del tenant oppure persone selezionate.
ALTER TABLE calendar_event ADD COLUMN audience varchar(10) NOT NULL DEFAULT 'ALL';
UPDATE calendar_event SET audience = 'PEOPLE' WHERE visibility = 'PRIVATE';
