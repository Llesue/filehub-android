# FileHub API notes

Notes collected while building the Android client. Paths are relative to
`/api/v1`. All IDs in examples are placeholders.

## Remote mounts

- `GET /roots` returns an `online` boolean for every root. Local roots are
  always `true`; remote roots are probed with a short, bounded request.
  Older servers omit the field, which the client treats as unknown.
- `REMOTE_OFFLINE` (HTTP 503) means the peer never answered: DNS, connect,
  timeout or a broken connection. Do not confuse it with HTTP 401/403 from
  the peer, which keep their own `REMOTE_TOKEN_INVALID` /
  `REMOTE_GRANT_REVOKED` / `FORBIDDEN` meanings.
- A remote root that disappears from `/roots` still maps to
  `sync_root_missing` on the client.

## Async jobs

- `POST /fs/copy`, `POST /fs/move`, `POST /archive/zip` and
  `POST /archive/unzip` return `{ "job_id": "...", "status": "queued" }`.
- Server 0.3.0 adds `preserve_mtime` to `POST /fs/copy` and `/fs/move`.
  It defaults to `true`; older servers ignore the field.
- `GET /jobs?since=` lists jobs; `GET /jobs/{id}` returns one job;
  `DELETE /jobs/{id}` cancels it.
- Status values: `queued`, `running`, `completed`, `failed`, `cancelled`.
  `progress`/`total` count items; `bytes_done`/`bytes_total` are optional.
- Server 0.3.0 adds optional `files`, `transport`, `phase` and
  `fallback_reason` to job JSON. Android currently ignores them; they are
  candidates for a richer transfer UI.
- Treat a missing job after a server restart as a failure, not as success.

## Directory listing

- `GET /list` entries include `readable`, `writable`, `can_delete` and
  `hardlink_count` on server 0.2.12+. Missing fields mean the old behaviour
  (`true`, `true`, `true`, `1`).
- Server 0.2.14 adds `hidden`. It covers dotfiles and the Windows hidden
  attribute. The server still filters hidden entries according to the user's
  `show_hidden` preference before returning the list.
- `GET /me/preferences` returns `preferences.show_hidden`; `PATCH` the same
  endpoint with `{ "show_hidden": true }` to update it. Android stores this
  preference on the server so web and mobile stay in sync.

## Text

- `GET /file/probe?root&path` returns `is_text`, `reason`, `size`,
  `encoding`, `bom`, `lossy`.
- `reason` is one of `text`, `lossy`, `empty`, `binary`, `too_large`.
  `lossy` still means text: the client shows a warning and can retry with a
  manually chosen encoding.
- `GET /file?root&path[&encoding]` returns the decoded content, `etag`,
  `size`, `modified`, `line_ending`, `writable`, `read_only_reason`,
  `encoding`, `bom`, `lossy`.
- `PUT /file?root&path` accepts `content`, `encoding`, `bom`, `force`.
  Send `If-Match: <etag>` for a normal save. `412` means the file changed;
  `413` is too large; `415` is not text; `422` means the chosen encoding
  cannot represent the content.
- A `404` from the editor endpoints means the server has text editing
  disabled, not that the file is missing.

## Storage and index

- `GET /usage` returns `quota_bytes`, `used_bytes`, `entry_count`,
  `max_entries`, `disks`, `computed_at`, `stale`, `computing`.
  `used_bytes: null` with `computing: true` means the first scan is running.
- `GET /version` returns `version`, `latest`, `update_available`,
  `check_enabled`.
- `GET /index/status?root&path` returns `status`, `entry_count`,
  `indexed_at`, `total_size_bytes`, `partial`, and the active `job`.
- `POST /index` with `{root, path, recursive}` returns a job id; poll the
  status endpoint until the directory is ready.

## Shares

- `PUT /shares/{id}` accepts `read_only`, `expires_at`, `clear_expires`,
  `password`, `clear_password`, `revoked`. It returns `{ "ok": true }` and
  does not return the password.
- A request that changes nothing returns `404`; send only changed fields.

## Media
- Server 0.3.2 adds `GET /fs/image-info?root&path` with `width`, `height`,
  `display_width`, `display_height`, `pixels`, `limit`, `previewable`,
  `reason` and optional `pages`. Android uses the display dimensions for
  high-resolution crops.
- `GET /thumb` accepts `page` and `panorama`; transparent previews are PNG.
- `GET /thumb/crop?root&path&x&y&w&h&scale&page&tiles=0` returns a
  high-resolution viewport crop. Coordinates are in the EXIF-oriented source
  image; local roots only. `tiles=0` avoids starting a tile build on mobile.
- `POST /fs/image-rotate` with `{root,path,direction}` (`cw`/`ccw`) rewrites
  JPEG/TIFF EXIF orientation; local roots only.
- `/properties` image objects add `color_space`, `pages`, `has_alpha`,
  `bit_depth`, `rotatable`, `animated`, `panorama`, `raw_preview` and
  `server_preview`.
- `/remote/mounts` returns `avatar_key`; Android uses it as the avatar URL
  cache identity because the server's avatar cache is now `no-store`.

- `GET /media/audio-info?root&path` returns `ffmpeg`, `tracks`,
  `default_track`, `has_supported_track`. Tracks include `index`, `codec`,
  `channels`, `language`, `default`, `supported`.
- `POST /media/transcode` with `{root, path, track}` returns `ready`/`job_id`.
  Poll the job, then play `GET /media/transcoded?root&path&track`.
- `GET /thumb/status?root&path&edge` returns `ready`, `missing` or `failed`
  with `reason`/`message`. `POST /thumb/retry` clears cached failures.
- `GET /fs/dir-size?root&path` returns `status`, `size`, `partial`; remote
  peers can truncate very large directories.
- Server 0.3.0 adds `actual_size`, `hardlink_files` and `mode` (`logical` or
  `disk`). `actual_size` can be `null` for old or cached remote results; the
  Android client only shows it when present and different from `size`.
- Server 0.4.2 may return `status=ready` with `partial=true`, `stale=true` and
  `refreshing=true` as soon as an indexed directory has a lower bound; a full
  scan runs in the background. Android keeps polling while `refreshing` is
  true and updates the exact size when it finishes.
- Server 0.4.1 adds `GET /thumb/tile-manifest` and `GET /thumb/tile` for local
  roots. Android keeps using `/thumb/crop?tiles=0` for high-resolution previews
  and does not start tile builds on mobile.
