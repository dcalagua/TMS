# ADR-020 - Delivery and document evidence in a private Supabase Storage bucket

**Status:** Accepted (product owner, 2026-10-12). Implemented as `SupabaseEvidenceStorage`.
**Date:** 2026-10-12
**Amends:** CLAUDE.md "deferred by decision: Storage" - lifted for evidence only.
**Constrained by:** ADR-002 (Flyway owns application DDL), ADR-006 (evidence behind
`EvidenceStoragePort`, private, no URL), ADR-018/019 (carrier photos are mandatory for a delivered
document)

## Context

ADR-006 put proof-of-delivery bytes behind `EvidenceStoragePort` and shipped a local-volume store,
naming Supabase Storage as "one more implementation with no change to any caller". QAS runs on Render
with an ephemeral disk: a volume store loses every photo on redeploy, and without a store the
carrier portal cannot report a document as delivered (the photo is mandatory, ADR-018).

## Decision

1. **Mode `SUPABASE`** of `tms.storage.evidence.mode`, implemented by `SupabaseEvidenceStorage`
   against the Storage REST API with the JDK HTTP client. No new dependency.
2. **A private bucket per project, `tms-evidence`**: `public = false`, 25 MB limit (the schema's own
   ceiling), images and PDF only. `storage.objects` carries **no policy**, so no browser key - anon,
   publishable or a user's JWT - can list or read it.
3. **Only the backend talks to the bucket**, with the project's `service_role` key held as a secret
   in the deployment (`TMS_EVIDENCE_SUPABASE_SERVICE_KEY`) and never logged (`toString` redacts it).
   Observed on 2026-10-12: Storage requires a JWT in `Authorization`; the newer `sb_secret_` keys
   are refused, so the legacy `service_role` JWT is the key to configure until Supabase changes that.
4. **Bytes still reach people only through the API**, after company, carrier and permission checks.
   No signed URL, no public URL (ADR-006 unchanged).
5. **Same keys as the volume store** (`<company>/<yyyy>/<MM>/<uuid>.<ext>`, `EvidenceKeys`), so a
   later move between stores is a copy and no row changes. A key of another company is refused
   before any request is sent.
6. **Size and checksum are computed by the backend** from the bytes read (bounded in memory by the
   configured ceiling) before the upload, so an oversized file is never sent and the stored checksum
   is the one of the stored bytes. Upload never overwrites (`x-upsert: false`).
7. **The bucket is platform configuration, not application schema.** It is created once per project
   (Storage API or dashboard), not by Flyway and not by a Supabase migration - ADR-002 is untouched.

## Consequences

- Evidence survives redeploys and works with more than one backend instance.
- The `service_role` key bypasses RLS on the whole project: it must only ever be in the backend's
  secret settings. Rotating it is a deployment change.
- `SupabaseEvidenceStorageLiveTest` verifies a real bucket on demand (skipped without its variables).
- Local development keeps `LOCAL` (the local Supabase stack runs with `storage.enabled = false`).

## Addendum (V89, 2026-11-30) - video evidence

**Status:** Accepted. Implemented with migration V89 alongside ADR-039.

Drivin's proof of delivery takes a video; ours took images and PDF only. A short clip of the
pallets left at the door, of the refused load or of the closed gate settles a dispute a photo does
not. Video is admitted under rules of its own, in both store modes (`LOCAL` and `SUPABASE`):

1. **Types are sniffed, never declared.** `video/mp4`, `video/webm` and `video/quicktime` (iPhone)
   are recognised from their magic numbers (`EvidenceContentSniffer`: the ISO-BMFF `ftyp` box and its
   brand, the EBML header with DocType `webm`, the classic QuickTime atoms) and the **sniffed** type is
   what is stored, recorded and served back. A HEIF still (`ftyp heic`), a Matroska file that is not
   WebM, or anything else declared as a video is refused with `400`. The declared type is only a hint
   (`video/*`, `application/octet-stream` or absent). Images and PDF keep ADR-006's declared-type
   allow-list for now.
2. **Its own size limit**: `tms.storage.evidence.max-video-size`, 30 MB by default (about a minute of
   720p from a phone), clamped to 100 MB - the VIDEO branch of `ck_delivery_evidence_size` and the
   ceiling of `ck_trip_exception_evidence_size` (V89). Photos keep 5 MB / 25 MB. **Duration is not
   enforced server-side**: it cannot be known without decoding the container, which the backend does
   not do; the size is the limit and the portal asks for short clips.
3. **Streaming.** The volume store already copied in 8 KB chunks. The Supabase store no longer holds
   the file in memory: it spools to a temporary file (counting and hashing as it goes, refusing one
   byte over the limit before anything is sent), uploads with `BodyPublishers.ofFile`, deletes the
   spool, and serves a download straight from the response stream when Storage declares its length.
4. **Where.** `delivery_evidence` gains the type `VIDEO` (portal: one `video` part on the delivery
   request). A video of an incident lives in the new `tms.trip_exception_evidence` (portal: the
   incident and the stop-failure endpoints accept `multipart/form-data` with one `video` part, in the
   same transaction and under the same `Idempotency-Key` as the report). The office lists and
   downloads them (`GET /planning/trips/{id}/exceptions/{exceptionId}/evidence[/{evidenceId}/content]`,
   `planning.trip:read`). Same keys, same privacy: no URL, `attachment`, `no-store`.
5. **Multipart envelope**: `spring.servlet.multipart.max-file-size` 32 MB and `max-request-size`
   64 MB (`TMS_MULTIPART_MAX_FILE_SIZE`, `TMS_MULTIPART_MAX_REQUEST_SIZE`). Raise them together with
   the video limit, never one alone.
6. **Operator step for `SUPABASE`** (platform configuration, not done by any migration): the
   `tms-evidence` bucket's allowed MIME types must add `video/mp4`, `video/webm` and
   `video/quicktime`, and its file size limit must be at least the configured video limit (100 MB
   covers every allowed setting). Until then Storage answers 415/413 and the API returns a readable
   `400`.
7. **Not printed.** The «Constancia de entrega» shows a «Video adjunto» line and link for the office;
   a video is never embedded in the printable page.

Offline: the web portal keeps a recorded video in its IndexedDB outbox only up to 15 MB (browser
storage quotas on low-end Android are the constraint, and a 30 MB blob per pending delivery would
evict the rest of the queue); a larger clip is accepted only with signal. The native Android app may
choose its own cap within the server's limit.
