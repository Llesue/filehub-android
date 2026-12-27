# Changelog

## v1.1.1 - 2026-12-27

### Changed

- Remote and local directory browsers now render through one shared component stack for headers, list/grid layouts, thumbnails, menus, empty/loading states, details, and search result cards across compact, wide, and landscape shells.
- Pull-to-refresh now uses the Material3 indicator with a minimum visible duration, so the spinner stays on screen until refresh completes or fails.

### Fixed

- Folder sync delete propagation now follows the configured direction: upload deletes remote files when deleted locally, download deletes local files when deleted remotely, reverse-side deletions are ignored, and both-changed cases remain conflicts.
- Folder sync no longer falsely blocks targets nested under a photo-sync root: overlap checks now use actual directories of selected albums, ignore disabled photo sync, and ignore entries from deselected albums, so a folder such as Download can sync bidirectionally.
- Local storage now follows the active dark or light theme on its standalone screen, so titles, icons, and file names stay readable in dark mode.
- Hidden local files and folders are dimmed like remote hidden entries in both list and grid views.
- Returning to the app silently refreshes the current local or remote directory, so external additions and deletions appear without manual refresh.

## v1.1.0 - 2026-12-26

### Added

- Optional local storage entry with file browsing, search, details, storage-volume switching, local copy/move, create/rename/delete, ZIP create/extract as resumable WorkManager tasks, and in-app preview for images, video, audio, PDF, text, and Markdown.
- Recursive copy and move between phone storage and FileHub roots, plus local-to-local copy/move from the local storage browser.
- Upload to FileHub from the Android share sheet and "Open with" in other apps, with private staging and target-folder confirmation before queueing.
- Multiple independent folder sync tasks per server, each with its own local folder, target, mode, schedule, baseline, conflicts, logs, and WorkManager state.
- On-demand local folder access permissions for Android 11+ all-files access, Android 8/9 legacy storage, and Android 10 legacy storage when supported; car head units without a working system tree picker fall back to direct path access.
- Line-style icons for the root list, server roots, remote roots, and a clearer phone-shaped local storage icon.
- Local Markdown relative images and links, Markdown outline support for setext/blockquote headings, and local text/Markdown preview editing with unsaved-change protection.

### Changed

- Local storage now shares the same browser behavior and tablet/landscape shells as remote roots: per-folder sorting/view/scroll memory, selection headers, list/grid cards, search, details, path bar, toolbar, and inline text/Markdown preview.
- Tablet wide mode keeps the sidebar and right-pane document, with the Markdown outline docked when space allows and a right-side drawer otherwise; phone landscape no longer forces the outline to occupy body width.
- Folder and photo sync batches continue in the same run with cumulative progress, stable cursors, and a "Continuing" state instead of reporting premature completion.
- Folder sync progress counts only files participating in the chosen direction and only real upload/download/delete/conflict actions.
- Wide-screen browser polish: single-column card rows on wide lists, responsive directory/root pickers and share cards, bottom-bar/navigation-bar insets, and IME handling on short screens.
- The "My" page is reorganized as a workbench with sync, transfer, share, local storage, theme, language, and app-lock entry points.

### Fixed

- Folder sync no longer includes remote-only files in the upload progress denominator or skip count, and checkpoint batches no longer loop over the same first files or report "complete" at 7.5%.
- Photo sync no longer drops the remaining photos after a checkpoint or repeats the same batch, and scan watermarks advance only after the whole run completes.
- Car Android 10 no longer fails local storage and folder selection with the ROM's unsupported tree-picker screen.
- Local image previews now switch images with a single-finger horizontal drag at normal zoom while keeping pinch zoom, double-tap zoom, and pan when enlarged.
- Fixed wide/landscape gaps: root error/login/retry/search states, restoring directory read-only state and scroll position when navigating back, stale selection across roots, hidden-files toggle in the tablet modal, long breadcrumb scrolling, and local storage list/card style consistency.
- Fixed local preview insets, save-failure editing state, unsaved-close confirmation, local video audio pause/resume, and PDF full-width behavior.

## v1.0.0 - 2026-12-24

Development has reached expectations, so FileHub Android is leaving frequent-update mode. Issues and suggestions are still welcome.

### Added

- Markdown tables wider than the viewport scroll horizontally on their own with bounded column widths, continuous borders, clickable cell links and a scrollbar hint; narrow tables keep fitting the screen.
- Tablet wide mode shows Markdown inline in the right content pane with the root/remote sidebar kept on the left and an outline pane on the right. The outline supports heading jump, active-heading highlight and an outline sheet on narrower screens.

### Fixed

- Photo sync no longer retries forever with `content hash does not match` when a failed entry's MediaStore size or mtime was stale: failed entries refresh metadata, hashes report the actual bytes read, stale entries migrate, and hash mismatches clear cached hashes and upload IDs.

## v0.2.5 - 2026-12-18

### Fixed

- Files uploaded from Android document pickers keep their original modification time instead of being stored at the filesystem's far-future limit (shown as 419 years later). Upload mtimes are now converted to Unix seconds and normalized before sending, including already queued transfers.

## v0.2.4 - 2026-12-18

### Added

- Markdown task checkboxes are larger, tappable, and write `[ ]` / `[x]` back to editable files; read-only files ignore taps.
- Markdown relative links open local files and folders inside the app; external links keep opening in the system browser.
- Markdown previews render callouts, `==highlight==`, `++insert++`, superscript and subscript syntax.
- Markdown code blocks can be long-pressed to copy their text.
- Directory sizes show the lower bound returned by server 0.4.2 immediately and keep polling until the background refresh completes.

### Changed

- Markdown previews over 300,000 characters show the first 300,000 with a notice; the editor keeps the full text.
- Markdown task list rendering uses the app's own checkbox span instead of the Markwon task list and strikethrough plugins.

### Fixed

- Markdown previews no longer jitter when scrolling to the bottom: rendering only runs when content or style changes, and the preview header stays fixed.

## v0.2.3 - 2026-12-13

### Added

- Search now understands the server's per-source status and fallback metadata. Offline, timed-out, unsupported and unindexed sources are shown instead of looking like an empty result.
- Search scopes: all locations, the current root, and the current folder. Current-folder searches fall back to all locations when the server finds no matches.
- Scoped and global searches both use the unified cursor pagination.
- A "local only" filter excludes remote roots from global search.
- Remote search results carry a remote badge.

### Changed

- Global search uses `/search/all` with the current scope and folder path. Server 0.4.0+ handles remote roots and multi-keyword queries; older servers keep the previous root search behaviour.
- Search result source status uses the server's `sources`, `fallback_reason` and `scope_index_state`.
- Directory picker is rebuilt as one compact card: inline root selector, a horizontally scrollable breadcrumb, 48dp folder rows, a parent row, and a fixed cancel/select footer. "Preserve modified time" moved to the move/copy confirmation, where the destination and item count are shown together.
- Manual path entry was removed from the directory picker, including photo and folder sync targets.
- Image details are now read-only. Rotate and download moved to the image preview overflow menu: details, download, rotate left, rotate right, delete. Delete stays last with a divider and error colour.
- Image property sections use tighter group spacing instead of one uniform gap for every row.
- Directory rows, breadcrumbs and dropdown menu items now meet the 48dp touch target.


## v0.2.1 - 2026-12-12

### Added

- Remote avatars use the server's stable `avatar_key`, so reusing a mount or grant cannot show another owner's cached avatar.
- RAW extensions now cover CR3, NRW, SR2, SRF, RAF, ORF, RW2, RWL, PEF, SRW, 3FR and IIQ. Previews still use the server's embedded JPEG.
- Image details show colour space, page count, alpha, bit depth, RAW/AVIF preview state, panorama and animation flags.
- Image preview can rotate JPEG/TIFF EXIF orientation left or right. The action is hidden on remote roots and older servers.
- Zoomed local images request a high-resolution viewport crop after gestures settle. Remote roots and unsupported formats keep the existing preview. The previous crop stays visible and translates while panning; the new crop is preloaded before it replaces the sharp layer.
- Double-tap now targets true 100% (one source pixel per screen pixel) when a local high-resolution crop is available. The redundant original-image button is hidden for those images.
- Animated GIF and WebP previews load the original file through Coil; API 26–27 plays GIFs with the legacy decoder, API 28+ also handles animated WebP.
- Folder sync now blocks delete propagation when either scan is incomplete, downloads through a temporary file instead of truncating the previous local copy, keeps pending conflicts sticky, and preserves upload resume IDs on failures.
- Sync runs checkpoint every 100 files or 5 minutes and continue in a new worker. Folder sync also verifies content by hash every 7 days, catching same-size/same-mtime changes.

### Changed

- The client is compatible with FileHub server 0.3.2–0.3.3; older servers hide the new image actions.
- Image and crop URLs carry the current preview version, so a rotation invalidates both Coil and server preview caches.


## v0.2.0 - 2026-12-06

### Added

- Directory details show actual disk usage and the number of hard-linked files when the server reports them (FileHub 0.3.0+). Older servers keep the previous directory-size display.
- Copy and move dialogs have a "preserve modified time" switch, on by default. The field is sent to the server and ignored by older versions.
- Hardware keyboard Tab inserts four-column indentation at the cursor in the text and Markdown editors. A selection is replaced, and Shift+Tab still moves focus.
- Read-only files use a lock icon in list and grid views instead of a text badge.
- Local roots use a server icon; remote roots without an owner avatar use a globe icon.
- Markdown table center and right alignment markers are covered by a regression test.

### Changed

- Version checks no longer show "update check failed" in My > Version. Failures are silent and keep the last known version.
- The client is compatible with FileHub server 0.3.0–0.3.1; 0.2.14 and older hide the new directory-size fields and the mtime switch.


## v0.1.14 - 2026-12-02

### Added

- Hardware keyboard shortcuts: F2 renames the single selected file or folder, and Ctrl/Cmd+S saves the open text document without closing it.
- A "show hidden files" switch stores the server preference and refreshes the browser. Hidden entries are shown semi-transparent, matching server 0.2.14's `hidden` flag.

### Fixed

- Markdown relative image resolution now matches server 0.2.14: percent-encoded paths from `marked` are decoded exactly once, `..` segments clamp at the root instead of failing, and a literal `%` is encoded once.
- The directory picker discards stale "load more" results when the root or path changes, so quickly switching locations cannot merge old files into the new folder.


## v0.1.13 - 2026-12-02

### Added

- Remote mounts can create single-file or single-folder public shares on server 0.2.12+. The share dialog explains that the server proxies the remote mount, keeps read-only mounts locked to read-only, and the share list marks proxied shares and upstream read-only state.
- Markdown previews resolve relative images (`pic.png`, `./shot.png`, `../assets/shot.png`) against the document folder, including Chinese and space-containing names. Images are fetched with the profile token only on the FileHub origin; external images stay anonymous.
- File entries carry the server's `readable` / `writable` / `can_delete` / `hardlink_count` fields. Unreadable files cannot be previewed or downloaded, write actions disappear on read-only entries, and details show the hard-link count.
- Remote folders can create ZIP archives on server 0.2.12+; older servers keep the previous behaviour and hide the action. Transfer pages show live speed and the server error code for each failed file.
- Server version parsing gates remote sharing, remote ZIP and permission-aware actions on 0.2.12+; unknown versions are treated as old.

### Fixed

- Markdown image previews no longer inherit the 1.533x text line spacing: image lines previously reserved extra blank height above the image, which made tall screenshots look hundreds of pixels away from the preceding text. Images now sit directly under their paragraph, and relative images still resolve through the authenticated download endpoint.
- Markdown previews are scrollable again: the selectable TextView swallowed vertical drags on MIUI/HyperOS, so long documents appeared stuck. Text selection is disabled in the preview while links still work.
- Coroutine cancellations are rethrown instead of being turned into `ct4 was canceled` / `t10 was canceled` banners. Switching servers, retrying and leaving a long operation no longer surfaces internal job names.
- The avatar URL now includes the user id (`?u=<id>&v=<version>`), matching server 0.2.9 and preventing a shared cache from reusing another account's avatar.
- Uploads go through a transport abstraction: the existing 4 MB chunked path remains the fallback and handles lost sessions by recreating the upload. Streaming upload stays disabled until the normal upload API contract is frozen.


## v0.1.12 - 2026-11-29

### Added

- Image and video previews have a delete action in the top bar with the existing confirmation flow. Deleting advances to the next item, falls back to the previous one, or closes the preview; the action is hidden on read-only roots.

### Fixed

- Video switching clears the loading spinner as soon as the player is ready or playing, including when Media3 does not emit a new first-frame event for a playlist transition. The 15-second safety timeout no longer reports “cannot play” while the video is actually playing.
- Avatar requests use per-profile, per-user cache keys, so switching accounts on the same server no longer shows the previous user's avatar. Re-authentication also rebuilds the image loader when the token changes.

## v0.1.11 - 2026-11-28

### Added

- App lock with fingerprint, face or the device screen lock. It locks on cold start and after one minute in the background; enabling and disabling both require authentication. The lock screen never renders server names, file names or thumbnails.
- Video preview uses a playlist for the current folder: swipe up for the next video and down for the previous one, and the player's previous/next buttons now switch videos. The current frame slides out and the next one slides in after its first frame; the next five seconds are preloaded and a spinner shows while waiting. Music stays paused for the whole preview and resumes only when it closes.
- Video playback continues to the next file when the current one ends and stops on the last file. Files whose resolution or codec the device cannot decode show a clear message instead of a black screen; swiping after an error rebuilds the playlist at the next item instead of leaving a spinner stuck.
- File details show the complete, untruncated file name and an absolute `yyyy-MM-dd HH:mm:ss` modified time instead of a relative label.
- Image and video previews keep the underlying file list at the current item, so closing the preview returns to the matching list position.
- File browsing defaults to newest-first (`Modified` descending) in list mode. Switching between list and grid always returns to the top, while each directory keeps its own sort, view and scroll state. Existing rows that still use the old name-ascending default are migrated.

### Changed

- File properties and details are now consistently labelled “Details” in both the overflow menu and preview menus.
- File type icons now use the FileHub web client's 24dp stroke set for all 22 categories, with new App, Library, Installer, Shortcut and Config file kinds and the web light/dark colour tokens.

### Fixed

- The wide/tablet, landscape and compact browsers no longer flash “No servers yet” or “Add a server” while the saved profiles are still loading; they show a loading state first.

## v0.1.10 - 2026-11-26

### Fixed

- Remote photo directories are now created top-down from the storage root. A missing intermediate folder (`DCIM`, `Music`) no longer surfaces as `parent directory does not exist`, so nested album paths such as `DCIM/Camera` and `Music/MV` upload correctly.

## v0.1.9 - 2026-11-26

### Fixed

- Android 13+ photo and folder sync now request notification permission, show a permission card when it is missing, and keep the foreground sync notification visible so manual sync continues after the app UI is closed.
- Foreground promotion failures are logged as a warning instead of being silently ignored.

## v0.1.8 - 2026-11-26

### Added

- Tablet and landscape server headers show the active server's favicon, with a letter/folder fallback when branding is missing or fails to load.
- Remote directories in the tablet sidebar and landscape roots column show the remote user's avatar, matching the phone root cards.
- Sync logs record each uploaded, skipped, failed and conflicting file for both photo and folder sync, including the skip reason and per-file uploads/downloads. The log keeps the newest 200 entries.
- Each sync run ends with a multi-line briefing: total files/bytes, duration, and uploaded/downloaded/skipped/conflict/failure counts; zero-count lines are omitted.
- The status card uses the same skipped/uploaded/downloaded/failed/conflict counts, hides zero counts, and no longer shows the queued hint while syncing.
- In landscape/wide layouts the status card is compact so the log pane gets more vertical space, and log entries can expand for the briefing.
- Photo sync now keeps MediaStore's full relative path in the remote layout (`DCIM/Camera`, `Pictures/WeiXin`) instead of flattening to the leaf album name; the album picker shows full paths.
- Existing photo entries migrate their remote path on the next scan. Move existing remote album folders to the new layout before syncing; the app updates entries and skips the moved files.
- Photo name conflicts are labelled as conflicts instead of a plain rename.

### Fixed

- Background sync no longer overwrites the persisted server list with an empty in-memory list when WorkManager starts the process without the UI; profile operations now load the persisted list before touching it.
- Removing the last server uses an explicit clear path, and the profile store refuses accidental empty writes.
- Profile decoding failures are logged instead of being silently treated as an empty server list.

## v0.1.7 - 2026-11-26

### Fixed

- Photo and folder sync rebuild their periodic WorkManager job on app startup when the job was lost or cancelled by an update, force-stop or system cleanup.
- The sync settings screen shows the real WorkManager state, the next scheduled time, and a rebuild action instead of only showing the saved configuration.
- Manual frequency no longer schedules a daily periodic job, and manual runs are not treated as overdue scheduled runs.
- Saving only the schedule no longer resets the incremental-scan watermarks because album IDs are compared as sets and stored in sorted order.

## v0.1.6 - 2026-11-26

### Added

- Daily photo sync scans only new, modified or failed photos through MediaStore watermarks, and logs a no-change run without walking the whole library.
- A fast skip reuses a completed entry when the local size/mtime and read mode are unchanged and the remote directory still lists the same name and size, avoiding per-photo hash requests.
- A full sync action with confirmation re-checks every photo; folder sync re-verifies every same-size file.
- Folder sync hashes and uploads SAF documents through `MediaStore.setRequireOriginal` when the document maps to a MediaStore item, so photos in folders keep GPS metadata.
- Sync run state exposes the current action (skip/upload/verify/rename/download/delete/conflict), and both sync screens label the normal action "Daily sync" and the deep scan "Full sync".
- The sync log follows the newest entry after the 200-entry cap and when the log dialog opens.

### Fixed

- Photo sync opens MediaStore items with `ACCESS_MEDIA_LOCATION` and `setRequireOriginal`, preserving GPS EXIF instead of uploading a location-redacted copy.
- Photo sync reuses the previous remote name, or the canonical name when its hash matches, so a renamed file no longer grows into `(2)`, `(3)` on every run.
- Legacy photo entries without an original-stream hash are adopted once instead of being renamed or re-uploaded.
- Cached photo and folder hashes are versioned by read mode, so hashes computed from redacted streams are ignored after location access is granted.
- A denied location permission is surfaced in both sync screens and logged, instead of silently dropping GPS metadata.
- Manual uploads of MediaStore URIs also use the original stream when location access is granted.
- Background sync probes the configured server addresses top to bottom and persists the first working one instead of failing on a stale base URL; a working LAN address is never skipped in favour of a public one.

### Improved

- Photo sync stops after a no-change incremental scan and reports it in the log.
- The sync action row places Full sync on the left and the daily action on the right.
- Folder sync skips unchanged files without hashing or transferring them and shows "Skipped (already present)" in the current action.

## v0.1.5 - 2026-11-26

### Added

- Shared sync run state for photo and folder sync with phase, block reason, cancel reason, run id, heartbeat, item/byte progress and stop/cancel flags.
- A bounded sync log (200 entries per sync kind) recording start, scan, plan, progress, failures and completion, shown in the right-hand pane.
- SHA-256 content hashing for photo and folder sync: local streaming hash with a per-entry cache, server capability detection, upload verification, same-name content comparison and same-size cross-name dedupe.
- A four-step state machine strip in the sync status card, with photo steps (prepare/scan/apply/done) and folder steps (scan/compare/apply/done).
- Notification progress for both sync kinds: overall bytes and counts, current file, transfer speed, stop/cancel/continue/retry actions, a completion summary and a privacy-safe lock-screen version.
- Conflicts page for folder sync with per-file keep-phone / keep-server resolution, followed by an automatic re-sync.
- Two-column share cards on wide screens, keeping the copy/QR/open actions on each card.

### Fixed

- MediaStore buckets that report the same `BUCKET_ID` under several case variants (`Camera` / `camera`) now resolve to one canonical album name for both the picker and the uploader.
- Changing a sync target now cancels the old worker and marks the run as target-changed instead of letting it keep writing into the old folder.
- A finishing worker can no longer overwrite a newer sync configuration; only the result fields are updated.
- Folder sync clears its three-way baseline when the target or direction changes, so the next run compares against the right target.
- Delete sync refuses to run when its target overlaps the photo sync target.
- Photo and folder sync can no longer run at the same time for one profile; the later run reports that another sync is running.
- Saving an overlapping folder/photo target now requires explicit confirmation.
- Stale active runs are shown as interrupted instead of a frozen progress bar.
- Servers without hash support, or hash endpoints returning 404/501, fall back to size+mtime without blocking sync.
- A `HASH_MISMATCH` response clears the upload session so the next run starts a fresh upload instead of reusing it.

### Improved

- Sync settings lock while a run is active, and the save button reflects dirty, saving, saved, running and target-changed states.
- Sync notifications are throttled and keep working when notification permission is denied.
- Sync log entries are one line each with long text ellipsized; start lines are blue, successful completions green, failures red, warnings amber, and timestamps use a lighter outline colour.
- The shares top bar no longer offers a paste-a-share-link entry; copy link and the QR card remain.
- All four utility pages use a 48dp compact toolbar, and the sync save action moved into the toolbar instead of occupying a bottom row.
- Photo and folder sync place options on the left and the live state machine plus log on the right; below 720dp they collapse to one column and the log opens as a dialog.
- The shares page no longer has a search field or filter chips; the card grid uses the full page width.
- Sync storage targets use a full-width picker with yellow folder icons, hidden offline/read-only roots, local/remote labels, and a top-right close button.
- Selecting a remote root shows a small circled warning next to "Storage"; tapping it explains that remote targets work without content hashing and fall back to name, size and modified time.
- Remote roots in the browser show the sharer's avatar, with a colored initial fallback; their "Remote" and "Online" badges sit on the name row and long names ellipsize instead of pushing badges away.
- Root cards use a bare yellow folder icon instead of a grey icon tile; folder contents are unchanged.
- The sync root field shows "Remote" as a blue inline badge on the same line as the directory name.
- First sign-in and admin password resets are handled inside the app: the login dialog collects a new password and calls the forced-change endpoint before creating the device token.
- An expired server token opens a prefilled "Sign in again" screen with only the password field; the server profile id is preserved so photo/folder sync configuration stays attached.
- Server cards show the last known server version as a `vX.Y.Z` badge next to the name, fetched for the active server and cached for the others when the list opens.
- An expired server card shows a "Sign in again" badge instead of a long error sentence; the whole card opens the re-authentication screen.
- Server order can be changed by long-pressing and dragging a card, in both the phone server list and the landscape/tablet server picker; the dragged card follows the finger, the other cards animate into their new slots, and the order is saved immediately.
- Phone, landscape and tablet server cards share one layout with the server icon, account name, version badge and re-authentication badge.
- Add-server, re-authentication and edit-server forms use a centred, width-limited column on landscape phones and tablets instead of stretching edge to edge.
- Share management calls the stop action "停止分享" and the rotate action "重置链接", matching the server and web UI.
- Stopped and expired share cards are dimmed, their copy/QR/open actions are disabled, and their menu only offers enable and delete.
- Re-enabling an expired share extends it by one day, the same behaviour as the web UI; the edit dialog no longer carries a redundant pause switch.
- Active share cards show a relative expiry ("过期：3天后") instead of a generic "有效" label.

## v0.1.4 - 2026-11-25

### Added

- Foreground-only SSE connection to `GET /api/v1/events` with automatic reconnect and backoff, a 60-second idle watchdog, a 401 stop and a 404/405 fallback to polling.
- Real-time job progress from `job.updated`; while SSE is connected the job poll drops from 1.5 seconds to a 15-second safety net, and reconnect/resync compensates once.
- Real-time quota from `usage.updated`, server version refresh from `updates.changed`, root online/order refresh from `roots.changed`, and settings/feature refresh; `resync` refetches the visible snapshot.
- Tablet and car layouts keep the same two-pane shell in portrait and landscape; the sidebar and list columns adapt to the available width instead of falling back to the phone portrait layout.
- PDF preview zooms down to a computed fit-page scale, so pinch-out stops with the whole page filling the viewport instead of shrinking the pager layer.
- Tablet-mode image previews on Android 11 and below use a neutral gradient lightbox instead of a thumbnail background or pure black.
- Deleting a root, or removing the root currently being browsed, returns the file browser to the root list instead of leaving stale contents.
- SSE parser and connection tests for multi-line data, CRLF, chunked input, request headers, reconnect, 401 and 404.
- Self-built syntax highlighting for JSON, XML, HTML, CSS and SQL in both preview and edit, without adding a dependency.
- Phone landscape uses a permanent left column with the server selector, roots, share management, quota and versions, while the right pane starts empty and follows folder drill-down; the left list switches to folder contents after a folder is opened. The server header, roots, shares, quota and versions share one scrolling column, so nothing is sticky.
- Car and tablet layouts use a fixed root sidebar and a right-hand file browser, with 1–4 list columns that adapt to width; tablet list rows are 76dp tall with 56dp thumbnails and 8dp spacing.
- The tablet now has a full-width top bar with the server picker, search aligned to the file list, list/grid switch, sort, theme toggle, upload and avatar.
- Selecting a folder on tablet navigates inside the right pane; the sidebar root selection stays fixed.
- Tablet list cards have a thin grey outline, a selection checkbox on the icon and a thicker row with a larger thumbnail; long-press opens an action menu with details, download, ZIP, share, rename, copy, move and delete.
- The tablet breadcrumb is a thin row, the shell hides the system status bar, and the context menu is wider with tighter item spacing.
- Images and video open in the existing fullscreen viewer/player, PDFs in the fullscreen PDF viewer with pinch zoom, a left page rail capped at eight visible page numbers, full-width pages in landscape and a top bar that overlays the page and hides while scrolling without resizing the document, and text/code/Markdown in the unified document screen.
- Phone landscape drops the bottom tab bar and drawer in favour of the permanent left column; the avatar enters My and the back arrow returns to browsing.
- Offline remote roots are collapsed by default on the Locations page; expanding shows them dimmed and tapping one only shows a “Directory offline” toast.

### Improved

- The inline preview pane and its text-preview fallback were removed; text always uses the unified document screen.
- The directory picker hides offline roots completely instead of offering them.
- File grid columns adapt from 2 to 6 instead of stopping at 3–4; root cards adapt up to 4 outlined columns on wide screens.
- The tablet sidebar holds roots, offline roots, share management, a thicker quota bar and server/client version lines with update hints; the avatar opens a narrow My popover without quota or versions, and the server name opens the server picker.
- Document text is capped at 880dp, and the tablet header is a single row with a separate breadcrumb.
- Landscape and wide layouts move upload and selection actions to the top instead of the FAB and bottom selection bar.
- Tablet text editing opens in a modal editor, and the text editor auto-saves 1.5 seconds after typing stops plus every 15 seconds while dirty.
- Landscape My actions use four columns when space allows, and the logout button is centred across layouts.
- Uploads that collide with an existing name are always auto-renamed; the client never overwrites or skips.

## v0.1.3 - 2026-11-24

### Fixed

- Moving or copying files from subdirectories now sends root-relative paths, so bulk operations no longer fail with “not found”.
- The move/copy directory picker no longer offers manual path entry; manual entry remains available for sync targets.
- A lost server connection marks the active server offline, and the directory retry re-probes every configured address before reloading.

## v0.1.2 - 2026-11-24

### Added

- File browser: long-press multi-select with a persistent bottom action bar showing the selected count plus move, share, delete and more; no per-row overflow menus, and back clears the selection.
- Bottom-right FAB with one icon-labelled create/upload sheet (folder, file, camera, upload files, photos/videos); pull-to-refresh replaces the old overflow refresh.
- List and grid views (2 columns on phones, 3–4 on tablets), with card-style grid tiles (image, name, size and time), large type icons, sharper shared thumbnails, video badges in grid only (no play badge in the list), selection state, paging and empty/skeleton states.
- Per-directory sort, view mode and scroll positions, persisted by server/root/path; list and grid remember separate positions.
- Compact custom bottom navigation with 22dp icons, a 2dp label gap and a 58dp bar.
- APK recognition with a green package icon, plus ebook, font, disk-image, design-file and torrent types; AAB is treated as an archive and subtitles as text.
- Multi-file collection shares (pure files only, up to 100, forced read-only) from the selection bar, with collection-aware share lists.
- Share QR card images: server identity, file/folder name or “N files”, type icon, expiry and password hint; forward, copy and long-press save, with TalkBack save action; the raw URL is omitted and the expiry/footer use the same size as the title, centred with a safe bottom margin.
- Permanent share deletion via `DELETE /shares/{id}/purge`, separate from revoke, with a clear irreversible warning.
- Unified document screen: preview is the read-only mode and Edit switches in place; one status bar (encoding, characters, EOL, size) and an Edit/Save action; the title collapses when scrolling and Back in edit mode returns to the preview.
- Encoding quick switch when detection is lossy: tap cycles candidates, long-press opens the full list; no silent automatic switching.
- Text and code wrap by default, remember the wrap preference per file, and keep line numbers aligned on wrapped visual lines; preview and edit use the same content margins and Markdown body typography.
- Undo/redo in the document overflow menu.
- Image preview has an independent fullscreen mode: single tap toggles, double-tap zoom enters fullscreen, zoom-out keeps it, and pinch only zooms.
- Video controls hidden means fullscreen: top bar and system status bar hide together and return with the controls.
- Music resumes after a video ends or the preview closes, unless the user paused/stopped/changed music during the video.
- Unified directory picker for move/copy and both sync screens: root switch, breadcrumbs, manual path, paging, new folder, refresh, read-only/offline badges, self/subfolder protection.
- Missing target folders ask for confirmation and are created segment by segment before selection.
- My page actions are visually consistent: Transfer and the sync/share/refresh entries are outlined buttons, Logout is filled in the error colour, and server removal lives only on the server list.
- Client update check from GitHub Releases with a 24-hour cache and a “new version” chip beside the client and server versions; the version card sits directly below the server card and has no refresh button.
- Storage quota is shown as a compact 38dp progress ring in the account card (percentage plus used/total), replacing the separate quota card; long server URLs are ellipsized on the account and edit-server screens.
- Search results support long-press multi-select, download and delete.
- Download name collisions append ` (1)`, ` (2)` on Android 9 and below instead of overwriting.
- Large code files stay responsive in the editor by skipping syntax colouring above 40k characters; the preview still highlights the full file.
- File names keep suffixes for APK, AAB, EPUB, fonts, disk images, design files, torrents and subtitles when middle-ellipsized.

### Changed

- Text and Markdown share a 15sp/23sp baseline; Markdown headings use 1.6/1.4/1.25/1.15/1.05/1.0 and code blocks 13sp; code files stay 14sp monospace.
- The old text preview header, duplicate encoding chip, copy-all and preview download action are gone.
- Share entry is hidden on remote roots because the deployed server cannot create shares there.

### Fixed

- Search selection keyed by root and path so identical names in different folders cannot collide.
## v0.1.1 - 2026-11-23

### Added

- Remote mounts expose online/offline/unknown state; browsing falls back to cached listings with an explicit offline banner, and directory/photo sync preflights the remote root and reports one failure instead of per-file spam.
- Image preview: single-tap chrome toggle, anchored pinch zoom with bounds, double-tap at 150% of 1:1, and a bottom-left original/preview switch with automatic fallback.
- Startup auto-connects the active server in address order while keeping the server page visible, without overriding notification deep links or the user's tab choice.
- Camera shortcut in the browser toolbar and empty folder state; photos upload to the folder where the shutter was pressed.
- Modal delete confirmation that lists every selected file name, with a numeric-code field when the server requires one; dismissal is disabled while the request runs.
- Server-side text probe with legacy encoding detection (UTF-16 without BOM, GBK/GB18030, Big5, Shift_JIS, EUC-KR, Windows-125x, ISO-8859-x); unknown files can open as text with lossy warnings.
- Reader-style text preview: document header with size, time, encoding, line-ending, character and BOM chips, a padded page surface, copy-all, download and direct encoding switching; lossy text gets an inline "try another encoding" action.
- Syntax highlighting for Kotlin, Java, Python, JavaScript/TypeScript, C/C++, Rust, Go, shell and other common grammars, using the bundled JetBrains Mono font; search matches are highlighted without losing syntax colours.
- Text editor with saved/unsaved state, a filled save action, tappable encoding and line-ending chips, LF/CRLF switching, find-in-file with match count and next/previous navigation, a symbol/Tab toolbar, a Markdown formatting bar, and side-by-side Markdown preview on wide screens.
- Editor themes: follow the app, fixed light, or sepia, persisted per device; the selected page colour paints the status/navigation bar area, the document header and the bottom status bar while a document is open.
- Unsupported file types open an action dialog (download, share, properties, open as text when possible) instead of a dead-end full-screen message; read failures use the same dialog.
- Shared empty/error states with an icon, an explanation and a single recovery action.
- On-demand directory sizes for local and remote roots, with a concurrency limit, polling for server-side scans, cache and `≥` marker for partial results.
- Unified relative time across file cards, details, search, sync pages and token validity, with unit tests.
- Global audio player backed by MediaSessionService: queue from the current folder, previous/next, seek, background and notification controls, collapsed/expanded layouts, and automatic stop on logout.
- Audio track discovery and transcoding fallback, with a track picker and clear ffmpeg/transcode errors.
- Long filenames keep their real suffix (`tar.gz`, `7z`, `3gp`) without misreading `.gitignore`, `Dockerfile`, `v1.2.3` or `file.2026`.
- PDF pages render at the available width and density, with a pixel cap and graceful failure.
- Asynchronous job polling for copy/move/ZIP/unzip with progress, cancel, completion refresh and server error messages.
- Storage quota card with computing/stale/error states and a 90% warning colour.
- Server version display and search index status with start-index action, progress and partial-result warning.
- Share editing: read-only, pause/resume, expiry, set/clear password; secrets stay masked.
- Thumbnail status and retry from the file menu and details dialog.
- Image details now include dimensions, format and localized EXIF keys with readable orientation values.
- Built-in file names (`Dockerfile`, `Makefile`, `LICENSE`, `.gitignore`, …) are recognized as code/text.

### Fixed

- Tapping an image in search results crashed with `IndexOutOfBoundsException` when the preview pager shrank to one page; search previews are now pinned to the selected image.
- Uploads now refresh the current directory after completion, debounced for batches, without refreshing unrelated folders.
- Content URIs keep `DATE_MODIFIED`, `DATE_TAKEN` or document modification time when uploading; unknown-size copies preserve the original mtime.
- Drag-reordering server addresses animates neighbouring rows using measured heights and snaps before committing the new order.
- Downloads use `Pictures/FileHub`, `Movies/FileHub` and `Downloads/FileHub` consistently, including public shares.

## v0.1.0 - 2026-11-22

### Added

- Native Android client skeleton: Kotlin, Compose Material 3, three-tab shell (Servers / Browse / Me).
- Multiple FileHub instances, password login, automatic per-device write token stored with Android Keystore.
- Location page with local roots and remote mounts; single-column tile cards, sort, cursor paging, thumbnails and read-only states.
- File operations: new folder/file, rename, multi-select delete with confirmation code, copy/move, properties, ZIP archive/extract.
- Search across all roots or the current root, with kind filters and result navigation.
- In-app previews: image zoom, Media3 video/audio, PDF pages, UTF-8 text.
- Background uploads (4 MiB chunks, resume, session recovery) and downloads (Range resume, MediaStore Downloads), with notifications and a transfer center.
- Photo sync: selectable albums, videos, album folders, mtime upload, Room dedupe state, periodic WorkManager sync.
- Folder sync: SAF folder, upload/download/two-way, three-way base state, conflicts kept without overwrite, optional deletion sync.
- Shares: create from a file/folder, password/expiry/read-only, QR code, revoke/rotate, public share viewer with ticket unlock and downloads.
- Theme override (system/light/dark), Chinese and English resources, edge-to-edge UI.
- Server favicons (branding icon with favicon fallback), editable server profiles, multi-address failover with per-server background sync.
- Drag handles in Add Server and Edit Server reorder addresses; the list order is the connection attempt order.
- Remote folder picker can create folders and load additional pages.
- FileHub-matched colored file icons (yellow folders), 8dp card rhythm, theme-aware text preview and Markdown rendering.
- Image long-press/more menu with properties, EXIF metadata and download.
- Compact file rows with folder sizes and a persistent directory metadata cache (Room, max 200 directories).
- Path pill with automatic scroll to the current directory.
- Separate photo/video Wi-Fi policies and one-time Wi-Fi catch-up after a metered run.
- Remote folder picker for photo and directory sync targets; typed paths remain supported.
- Shared remote-directory ensurer that handles existing folders on both new and older FileHub servers.
- Sync locking per profile, per-profile notifications with server name, and cleanup on logout/remove.
- Catch-up sync when the app opens after a missed schedule; token failures disable the affected sync.
- Search result paths are normalized before opening.
- Server failover probes addresses in the configured order instead of always trying the last working address first.
- Adaptive launcher icon and in-app brand mark generated from the supplied SVG.
- Markdown tables, task lists, strikethrough and links.
- Double-tap image zoom and a persistent blurred image backdrop.
- All editable fields dismiss the keyboard/focus on Done; Save/Connect actions still submit.
- Edit Server address fields accept Done again instead of leaving the field in edit mode.

### Fixed

- Photo sync failed after the first file when the remote directory already existed (HTTP 500 from legacy servers).
- Folder sync could upload the same file twice per decision pass.
- Sync notifications from multiple servers overwrote each other.
- Missing target roots or expired tokens now disable the affected sync instead of retrying forever.
- Manual sync ignored Wi-Fi/charging constraints; the sync screen now explains when the run is queued behind those constraints.
- Changing the photo sync target folder now asks before clearing completed records; switching roots shows that the target path will be recreated under the new root.
- Sync notifications now open the matching photo/folder sync screen.
- Delete confirmation now displays the server-provided 4-digit code instead of an empty input.
- Sign-in validity shows the expiry suffix and remaining days so 2027 is not mistaken for tomorrow.

### Notes

- Release APK is not published until the user signs off.
- FileHub 0.2.1 is required for preserving photo timestamps; older servers degrade with a warning.
- Periodic WorkManager runs are best-effort; OEM battery policies and force-stop can delay or cancel them.
