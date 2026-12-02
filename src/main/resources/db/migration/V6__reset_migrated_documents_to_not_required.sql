-- HU-42 / D-08 (v1.1): los documentos que V5 pasó a APPROVED vuelven a NOT_REQUIRED.
-- Válido solo mientras no exista la aprobación (HU-37): todo APPROVED proviene de V5.
UPDATE documents SET workflow_status = 'NOT_REQUIRED' WHERE workflow_status = 'APPROVED';
