import React, { useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  ClipboardPaste,
  Download,
  ExternalLink,
  FolderArchive,
  KeyRound,
  Link2,
  Loader2,
  ShieldAlert,
  UserRound,
  X,
} from 'lucide-react';
import { ApiModal } from './components/ApiModal.jsx';
import { ReelCard } from './components/ReelCard.jsx';
import { downloadSelectedAsZip, downloadSingleVideo } from './services/downloader.js';
import {
  fetchAuthorizedGraphReels,
  fetchProfileReelsFromBackend,
  probeDirectVideoUrl,
  resolveUrlsViaBackend,
  verifyBackend,
  verifyGraphToken,
} from './services/instagramService.js';
import {
  classifyDirectUrl,
  extractInstagramShortcode,
  extractUrlsFromMultiline,
  formatBytes,
  parseInstagramProfile,
} from './utils/urlValidator.js';

export default function App() {
  const [mode, setMode] = useState('profile');
  const [profileInput, setProfileInput] = useState('');
  const [directInput, setDirectInput] = useState('');
  const [isFetching, setIsFetching] = useState(false);
  const [inputError, setInputError] = useState(null);
  const [statusMessage, setStatusMessage] = useState(null);
  const [limitation, setLimitation] = useState(null);
  const [probeErrors, setProbeErrors] = useState([]);
  const [items, setItems] = useState([]);

  // Authorization state (memory only — never saved to localStorage)
  const [apiModalOpen, setApiModalOpen] = useState(false);
  const [authTab, setAuthTab] = useState('backend');
  const [backendUrlInput, setBackendUrlInput] = useState('');
  const [backendTokenInput, setBackendTokenInput] = useState('');
  const [backendState, setBackendState] = useState({ status: 'disconnected', data: null, error: null });

  const [graphHost, setGraphHost] = useState('instagram');
  const [graphTokenInput, setGraphTokenInput] = useState('');
  const [graphIgUserIdInput, setGraphIgUserIdInput] = useState('');
  const [graphState, setGraphState] = useState({ status: 'disconnected', data: null, error: null });

  // Batch download / ZIP state
  const [batchState, setBatchState] = useState({ status: 'idle' });
  const abortControllerRef = useRef(null);

  const liveProfileCheck = useMemo(() => {
    if (mode !== 'profile' || !profileInput.trim()) return null;
    return parseInstagramProfile(profileInput);
  }, [mode, profileInput]);

  const detectedDirectUrls = useMemo(() => {
    if (mode !== 'direct' || !directInput.trim()) return [];
    return extractUrlsFromMultiline(directInput);
  }, [mode, directInput]);

  const selectedItems = useMemo(() => items.filter((i) => i.selected), [items]);
  const selectedCount = selectedItems.length;
  const allSelected = items.length > 0 && selectedCount === items.length;
  const selectedKnownBytes = useMemo(
    () =>
      selectedItems
        .filter((i) => i.contentLengthBytes > 0)
        .reduce((sum, i) => sum + i.contentLengthBytes, 0),
    [selectedItems]
  );

  const isBatchBusy = batchState.status === 'running';
  const isBackendConnected = backendState.status === 'connected';
  const isGraphConnected = graphState.status === 'connected';
  const isAnyConnected = isBackendConnected || isGraphConnected;

  function patchItem(id, patch) {
    setItems((prev) => prev.map((it) => (it.id === id ? { ...it, ...patch } : it)));
  }

  async function handlePaste() {
    try {
      const text = (await navigator.clipboard.readText()).trim();
      if (!text) {
        setStatusMessage('Clipboard is empty.');
        return;
      }
      if (mode === 'profile') {
        setProfileInput(text);
        setInputError(null);
      } else {
        setDirectInput((prev) => (prev.trim() ? `${prev.trimEnd()}\n${text}` : text));
        setInputError(null);
      }
    } catch {
      setStatusMessage('Clipboard access blocked by browser. Long-press inside the field to paste.');
    }
  }

  async function handleConnectBackend() {
    setBackendState({ status: 'verifying', data: null, error: null });
    try {
      const info = await verifyBackend(backendUrlInput, backendTokenInput);
      setBackendState({ status: 'connected', data: info, error: null });
      if (!profileInput.trim() && info.username) {
        setProfileInput(`https://www.instagram.com/${info.username}/`);
      }
      setLimitation(null);
      setApiModalOpen(false);
      setStatusMessage(
        info.username
          ? `Connected to secure backend (@${info.username}).`
          : 'Connected to secure backend.'
      );
    } catch (err) {
      setBackendState({ status: 'error', data: null, error: err.message || 'Could not reach backend.' });
    }
  }

  function handleDisconnectBackend() {
    setBackendState({ status: 'disconnected', data: null, error: null });
    setBackendTokenInput('');
    setApiModalOpen(false);
    setStatusMessage('Backend connection cleared from memory.');
  }

  async function handleConnectGraph() {
    setGraphState({ status: 'verifying', data: null, error: null });
    try {
      const info = await verifyGraphToken(graphHost, graphTokenInput, graphIgUserIdInput);
      setGraphState({ status: 'connected', data: info, error: null });
      if (!profileInput.trim() && info.username) {
        setProfileInput(`https://www.instagram.com/${info.username}/`);
      }
      setLimitation(null);
      setApiModalOpen(false);
      setStatusMessage(`Connected to @${info.username} via official Meta Graph API.`);
    } catch (err) {
      setGraphState({ status: 'error', data: null, error: err.message || 'Token verification failed.' });
    }
  }

  function handleDisconnectGraph() {
    setGraphState({ status: 'disconnected', data: null, error: null });
    setGraphTokenInput('');
    setGraphIgUserIdInput('');
    setApiModalOpen(false);
    setStatusMessage('Graph API token cleared from memory.');
  }

  async function handleFetchProfile(e) {
    e.preventDefault();
    setInputError(null);
    setProbeErrors([]);
    setStatusMessage(null);

    const parsed = parseInstagramProfile(profileInput);
    if (!parsed.valid) {
      setInputError(parsed.reason);
      setLimitation(null);
      return;
    }
    setProfileInput(parsed.canonicalUrl);

    if (isBackendConnected) {
      setIsFetching(true);
      setLimitation(null);
      try {
        const fetched = await fetchProfileReelsFromBackend(
          backendState.data,
          parsed.canonicalUrl,
          parsed.username
        );
        setItems(fetched);
        setStatusMessage(
          fetched.length
            ? `Loaded ${fetched.length} authorized video(s) from your backend.`
            : `Your backend returned 0 downloadable Reels for @${parsed.username}.`
        );
      } catch (err) {
        setInputError(err.message || 'Backend failed to retrieve authorized Reels.');
      } finally {
        setIsFetching(false);
      }
      return;
    }

    if (isGraphConnected) {
      const connectedUser = graphState.data.username.toLowerCase();
      if (connectedUser !== parsed.username && connectedUser !== graphState.data.userId) {
        setLimitation({
          title: `Token belongs to @${graphState.data.username}`,
          detail: `Official Meta Graph API tokens can only retrieve Reels for the authorized account (@${graphState.data.username}), not @${parsed.username}. Enter @${graphState.data.username}, connect a different account, or switch to Direct URLs.`,
          profileUrl: parsed.canonicalUrl,
        });
        return;
      }

      setIsFetching(true);
      setLimitation(null);
      try {
        const fetched = await fetchAuthorizedGraphReels(graphState.data);
        setItems(fetched);
        setStatusMessage(
          fetched.length
            ? `Loaded ${fetched.length} authorized video(s) from @${graphState.data.username}.`
            : `No downloadable Reels or Videos were returned for @${graphState.data.username}.`
        );
      } catch (err) {
        setInputError(err.message || 'Meta Graph API failed to retrieve Reels.');
      } finally {
        setIsFetching(false);
      }
      return;
    }

    setLimitation({
      title: 'Authorized backend or API required',
      detail: `Instagram blocks unauthenticated profile-wide Reel retrieval for @${parsed.username}. ReelGrab never scrapes profiles or bypasses login and privacy restrictions. Connect your secure authorized backend, connect an official Meta Graph API token, or switch to Direct URLs.`,
      profileUrl: parsed.canonicalUrl,
    });
  }

  async function handleFetchDirectUrls(e) {
    e.preventDefault();
    setInputError(null);
    setLimitation(null);
    setProbeErrors([]);
    setStatusMessage(null);

    const urls = extractUrlsFromMultiline(directInput);
    if (!urls.length) {
      setInputError('Paste one or more Instagram Reel URLs or direct HTTPS video links.');
      return;
    }

    const batch = urls.slice(0, 25);
    const igUrls = [];
    const directCandidates = [];
    batch.forEach((url) => {
      if (classifyDirectUrl(url).type === 'instagram') igUrls.push(url);
      else directCandidates.push(url);
    });

    setIsFetching(true);
    const nextItems = [];
    const nextErrors = [];

    try {
      if (directCandidates.length > 0) {
        const results = await Promise.all(directCandidates.map((u) => probeDirectVideoUrl(u)));
        results.forEach((res) => {
          if (res.ok) nextItems.push(res.item);
          else nextErrors.push(res.error);
        });
      }

      if (igUrls.length > 0) {
        if (isBackendConnected) {
          try {
            const resolved = await resolveUrlsViaBackend(backendState.data, igUrls);
            nextItems.push(...resolved.items);
            nextErrors.push(...resolved.errors);
          } catch (err) {
            igUrls.forEach((url) => {
              nextErrors.push({
                url,
                reason: err.message || 'Backend URL resolution failed.',
                isInstagramWebpage: true,
              });
            });
          }
        } else if (isGraphConnected) {
          try {
            const owned = await fetchAuthorizedGraphReels(graphState.data);
            const byCode = new Map();
            owned.forEach((item) => {
              const code = item.permalink ? extractInstagramShortcode(item.permalink) : null;
              if (code) byCode.set(code, item);
            });
            igUrls.forEach((url) => {
              const code = extractInstagramShortcode(url);
              const matched = code ? byCode.get(code) : null;
              if (matched) nextItems.push(matched);
              else {
                nextErrors.push({
                  url,
                  reason: `Not found in @${graphState.data.username}'s authorized Meta Graph API media.`,
                  isInstagramWebpage: true,
                });
              }
            });
          } catch (err) {
            igUrls.forEach((url) => {
              nextErrors.push({
                url,
                reason: err.message || 'Failed to match Reel URL against Graph API.',
                isInstagramWebpage: true,
              });
            });
          }
        } else {
          igUrls.forEach((url) => {
            nextErrors.push({
              url,
              reason:
                'Instagram Reel URLs require your authorized backend or official Meta Graph API connection. ReelGrab never scrapes or bypasses Instagram restrictions.',
              isInstagramWebpage: true,
            });
          });
        }
      }

      if (urls.length > 25) {
        nextErrors.push({
          url: 'Batch limit',
          reason: 'Only the first 25 URLs were checked in one batch.',
          isInstagramWebpage: false,
        });
      }

      setItems((prev) => {
        const existingIds = new Set(prev.map((i) => i.id));
        const uniqueNew = nextItems.filter((i) => !existingIds.has(i.id));
        return [...uniqueNew, ...prev];
      });
      setProbeErrors(nextErrors);
      if (nextItems.length > 0) {
        setStatusMessage(
          `Verified ${nextItems.length} authorized video(s).${
            nextErrors.length ? ` ${nextErrors.length} unavailable.` : ''
          }`
        );
      }
    } finally {
      setIsFetching(false);
    }
  }

  function handleToggleSelect(id) {
    setItems((prev) => prev.map((it) => (it.id === id ? { ...it, selected: !it.selected } : it)));
  }

  function handleToggleSelectAll() {
    const nextVal = !allSelected;
    setItems((prev) => prev.map((it) => ({ ...it, selected: nextVal })));
  }

  function handleRemoveItem(id) {
    setItems((prev) => prev.filter((it) => it.id !== id));
  }

  async function handleDownloadOne(id) {
    if (isBatchBusy) return;
    const item = items.find((i) => i.id === id);
    if (!item) return;

    patchItem(id, { status: 'downloading', progress: 0, bytesDownloaded: 0, errorMessage: null });
    try {
      const result = await downloadSingleVideo(item, (bytes, total) => {
        patchItem(id, {
          status: 'downloading',
          bytesDownloaded: bytes,
          progress: total > 0 ? Math.min(1, bytes / total) : -1,
        });
      });
      patchItem(id, {
        status: 'done',
        bytesDownloaded: result.bytesWritten,
        progress: 1,
        errorMessage: null,
      });
    } catch (err) {
      patchItem(id, {
        status: 'error',
        progress: 0,
        errorMessage: err.message || 'Download failed.',
      });
    }
  }

  async function handleDownloadSelectedZip() {
    if (!selectedItems.length || isBatchBusy) return;
    const controller = new AbortController();
    abortControllerRef.current = controller;

    setBatchState({
      status: 'running',
      isZip: true,
      currentIndex: 1,
      totalCount: selectedItems.length,
      currentTitle: selectedItems[0].title,
      overallProgress: 0,
      bytesDownloaded: 0,
      totalBytes: selectedItems[0].contentLengthBytes,
    });

    try {
      const result = await downloadSelectedAsZip(
        selectedItems,
        (id, statusPatch) => patchItem(id, statusPatch),
        (progress) => setBatchState({ status: 'running', isZip: true, ...progress }),
        controller.signal
      );
      setBatchState({
        status: 'done',
        isZip: true,
        filename: result.zipFilename,
        succeededCount: result.succeededCount,
        failedItems: result.failedItems,
        totalBytes: result.totalBytes,
      });
    } catch (err) {
      if (err.name === 'AbortError') {
        setBatchState({ status: 'cancelled' });
      } else {
        setBatchState({ status: 'error', message: err.message || 'ZIP download failed.' });
      }
    } finally {
      abortControllerRef.current = null;
    }
  }

  async function handleDownloadSelectedSeparate() {
    if (!selectedItems.length || isBatchBusy) return;
    if (selectedItems.length === 1) {
      handleDownloadOne(selectedItems[0].id);
      return;
    }

    const controller = new AbortController();
    abortControllerRef.current = controller;
    let succeededCount = 0;
    let totalBytes = 0;
    const failedItems = [];

    try {
      for (let i = 0; i < selectedItems.length; i += 1) {
        const item = selectedItems[i];
        if (controller.signal.aborted) {
          const abortErr = new Error('Cancelled');
          abortErr.name = 'AbortError';
          throw abortErr;
        }
        patchItem(item.id, { status: 'downloading', progress: 0, bytesDownloaded: 0, errorMessage: null });
        setBatchState({
          status: 'running',
          isZip: false,
          currentIndex: i + 1,
          totalCount: selectedItems.length,
          currentTitle: item.title,
          overallProgress: i / selectedItems.length,
          bytesDownloaded: 0,
          totalBytes: item.contentLengthBytes,
        });

        try {
          const res = await downloadSingleVideo(
            item,
            (received, total) => {
              const frac = total > 0 ? Math.min(1, received / total) : 0.45;
              patchItem(item.id, {
                status: 'downloading',
                bytesDownloaded: received,
                progress: total > 0 ? frac : -1,
              });
              setBatchState({
                status: 'running',
                isZip: false,
                currentIndex: i + 1,
                totalCount: selectedItems.length,
                currentTitle: item.title,
                overallProgress: (i + frac) / selectedItems.length,
                bytesDownloaded: received,
                totalBytes: total,
              });
            },
            controller.signal
          );
          succeededCount += 1;
          totalBytes += res.bytesWritten;
          patchItem(item.id, { status: 'done', bytesDownloaded: res.bytesWritten, progress: 1 });
        } catch (err) {
          if (err.name === 'AbortError') throw err;
          const msg = err.message || 'Download failed.';
          failedItems.push({ title: item.title, reason: msg });
          patchItem(item.id, { status: 'error', progress: 0, errorMessage: msg });
        }
      }

      if (succeededCount > 0) {
        setBatchState({
          status: 'done',
          isZip: false,
          filename: `${succeededCount} video file(s)`,
          succeededCount,
          failedItems,
          totalBytes,
        });
      } else {
        setBatchState({
          status: 'error',
          message: failedItems[0]?.reason || 'All selected downloads failed.',
        });
      }
    } catch (err) {
      if (err.name === 'AbortError') setBatchState({ status: 'cancelled' });
      else setBatchState({ status: 'error', message: err.message || 'Download failed.' });
    } finally {
      abortControllerRef.current = null;
    }
  }

  return (
    <div className="app-shell">
      <main className="mobile-container">
        <header className="top-header">
          <div className="brand-wrap">
            <img
              src={`${import.meta.env.BASE_URL}favicon.svg`}
              alt="ReelGrab mark"
              className="brand-logo"
              width="38"
              height="38"
            />
            <div>
              <h1 className="brand-name">ReelGrab</h1>
              <p className="brand-tagline">Authorized Reels &amp; direct video downloader</p>
            </div>
          </div>

          <button
            type="button"
            className={`status-pill ${isAnyConnected ? 'connected' : ''}`}
            onClick={() => setApiModalOpen(true)}
          >
            {isAnyConnected ? <CheckCircle2 size={15} /> : <KeyRound size={15} />}
            <span>
              {isBackendConnected ? 'Backend' : isGraphConnected ? 'API Ready' : 'Connect API'}
            </span>
          </button>
        </header>

        <nav className="segmented-control" aria-label="Input mode">
          <button
            type="button"
            className={`seg-btn ${mode === 'profile' ? 'active' : ''}`}
            onClick={() => {
              setMode('profile');
              setInputError(null);
            }}
          >
            <UserRound size={17} />
            <span>Profile URL</span>
          </button>
          <button
            type="button"
            className={`seg-btn ${mode === 'direct' ? 'active' : ''}`}
            onClick={() => {
              setMode('direct');
              setInputError(null);
              setLimitation(null);
            }}
          >
            <Link2 size={17} />
            <span>Direct URLs</span>
          </button>
        </nav>

        <form
          className="input-card"
          onSubmit={mode === 'profile' ? handleFetchProfile : handleFetchDirectUrls}
        >
          <div className="card-label-row">
            <label
              className="field-label no-margin"
              htmlFor={mode === 'profile' ? 'profile-url-input' : 'direct-urls-input'}
            >
              {mode === 'profile'
                ? 'Instagram profile URL'
                : 'Instagram Reel or HTTPS video URLs'}
            </label>
            <div className="label-actions">
              {(mode === 'profile' ? profileInput : directInput) && (
                <button
                  type="button"
                  className="text-btn muted"
                  onClick={() => {
                    if (mode === 'profile') {
                      setProfileInput('');
                      setLimitation(null);
                    } else {
                      setDirectInput('');
                      setProbeErrors([]);
                    }
                    setInputError(null);
                  }}
                >
                  Clear
                </button>
              )}
              <button type="button" className="text-btn" onClick={handlePaste}>
                <ClipboardPaste size={15} />
                <span>Paste</span>
              </button>
            </div>
          </div>

          {mode === 'profile' ? (
            <input
              id="profile-url-input"
              type="text"
              inputMode="url"
              className={`text-input ${
                inputError || (liveProfileCheck && !liveProfileCheck.valid) ? 'invalid' : ''
              }`}
              placeholder="https://www.instagram.com/username/"
              value={profileInput}
              onChange={(e) => {
                setProfileInput(e.target.value);
                setInputError(null);
              }}
            />
          ) : (
            <textarea
              id="direct-urls-input"
              rows={3}
              className={`text-input textarea ${inputError ? 'invalid' : ''}`}
              placeholder="Paste multiple Reel URLs or direct .mp4 / .mov / .webm links (one per line)"
              value={directInput}
              onChange={(e) => {
                setDirectInput(e.target.value);
                setInputError(null);
              }}
            />
          )}

          {inputError && <p className="field-feedback error">{inputError}</p>}
          {!inputError && mode === 'profile' && liveProfileCheck?.valid && (
            <p className="field-feedback success">Valid profile: @{liveProfileCheck.username}</p>
          )}
          {!inputError && mode === 'profile' && liveProfileCheck && !liveProfileCheck.valid && (
            <p className="field-feedback error">{liveProfileCheck.reason}</p>
          )}
          {!inputError && mode === 'direct' && detectedDirectUrls.length > 0 && (
            <p className="field-feedback muted">
              {detectedDirectUrls.length} URL{detectedDirectUrls.length === 1 ? '' : 's'} detected
            </p>
          )}

          <button type="submit" className="btn-primary full" disabled={isFetching}>
            {isFetching ? (
              <>
                <Loader2 size={19} className="spin" />
                <span>Checking…</span>
              </>
            ) : mode === 'profile' ? (
              <>
                <Download size={19} />
                <span>Fetch All Reels</span>
              </>
            ) : (
              <>
                <Link2 size={19} />
                <span>Load Video URLs</span>
              </>
            )}
          </button>
        </form>

        {statusMessage && (
          <div className="status-banner">
            <span>{statusMessage}</span>
            <button
              type="button"
              className="mini-icon-btn"
              onClick={() => setStatusMessage(null)}
              aria-label="Dismiss message"
            >
              <X size={16} />
            </button>
          </div>
        )}

        {limitation && (
          <section className="limitation-card" aria-label="Instagram API limitation">
            <div className="limitation-top">
              <span className="limitation-icon">
                <ShieldAlert size={20} />
              </span>
              <div>
                <h2>{limitation.title}</h2>
                <p>{limitation.detail}</p>
              </div>
            </div>
            <div className="limitation-actions">
              <button
                type="button"
                className="btn-primary"
                onClick={() => {
                  setMode('direct');
                  setLimitation(null);
                }}
              >
                <Link2 size={16} />
                <span>Use Direct URLs</span>
              </button>
              <button
                type="button"
                className="btn-outline"
                onClick={() => setApiModalOpen(true)}
              >
                <KeyRound size={16} />
                <span>Connect Backend / API</span>
              </button>
              {limitation.profileUrl && (
                <a
                  href={limitation.profileUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="btn-outline link-btn"
                >
                  <ExternalLink size={16} />
                  <span>Open Profile</span>
                </a>
              )}
            </div>
          </section>
        )}

        {probeErrors.length > 0 && (
          <section className="probe-errors-card">
            <div className="probe-errors-head">
              <div className="probe-errors-title">
                <AlertCircle size={18} />
                <span>
                  {probeErrors.length === 1
                    ? '1 URL could not be loaded'
                    : `${probeErrors.length} URLs could not be loaded`}
                </span>
              </div>
              <button
                type="button"
                className="mini-icon-btn"
                onClick={() => setProbeErrors([])}
                aria-label="Dismiss errors"
              >
                <X size={16} />
              </button>
            </div>
            {probeErrors.slice(0, 5).map((err, idx) => (
              <div key={`${err.url}-${idx}`} className="probe-error-item">
                <div className="probe-url">{err.url}</div>
                <div className="small-text">{err.reason}</div>
                {err.isInstagramWebpage && (
                  <div className="probe-actions">
                    <button
                      type="button"
                      className="text-btn"
                      onClick={() => setApiModalOpen(true)}
                    >
                      Connect Backend / API
                    </button>
                    <a
                      href={err.url}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="text-btn link-btn"
                    >
                      Open
                    </a>
                  </div>
                )}
              </div>
            ))}
          </section>
        )}

        {batchState.status !== 'idle' && (
          <section
            className={`batch-banner ${
              batchState.status === 'done'
                ? 'success'
                : batchState.status === 'error'
                ? 'error'
                : ''
            }`}
          >
            {batchState.status === 'running' && (
              <>
                <div className="batch-head">
                  <span className="batch-title">
                    <FolderArchive size={18} />
                    <span>
                      {batchState.isZip ? 'Packaging' : 'Saving'} {batchState.currentIndex}/
                      {batchState.totalCount} · {batchState.currentTitle}
                    </span>
                  </span>
                  <button
                    type="button"
                    className="text-btn error-text"
                    onClick={() => abortControllerRef.current?.abort()}
                  >
                    Cancel
                  </button>
                </div>
                <div className="progress-track">
                  <div
                    className="progress-fill coral"
                    style={{ width: `${Math.round(batchState.overallProgress * 100)}%` }}
                  />
                </div>
                <div className="batch-foot">
                  <span>
                    {batchState.totalBytes > 0
                      ? `${formatBytes(batchState.bytesDownloaded)} / ${formatBytes(batchState.totalBytes)}`
                      : formatBytes(batchState.bytesDownloaded)}
                  </span>
                  <strong>{Math.round(batchState.overallProgress * 100)}%</strong>
                </div>
              </>
            )}

            {batchState.status === 'done' && (
              <div className="batch-done">
                <CheckCircle2 size={20} className="success-text" />
                <div className="alert-grow">
                  <strong>
                    {batchState.isZip
                      ? batchState.failedItems.length
                        ? `ZIP saved (${batchState.succeededCount} ok, ${batchState.failedItems.length} failed)`
                        : `ZIP saved (${batchState.succeededCount} videos)`
                      : `Downloaded ${batchState.succeededCount} video(s)`}
                  </strong>
                  <div className="small-text">
                    {batchState.filename} · {formatBytes(batchState.totalBytes)}
                  </div>
                </div>
                <button
                  type="button"
                  className="mini-icon-btn"
                  onClick={() => setBatchState({ status: 'idle' })}
                  aria-label="Dismiss"
                >
                  <X size={16} />
                </button>
              </div>
            )}

            {batchState.status === 'error' && (
              <div className="batch-done">
                <AlertCircle size={20} className="error-text" />
                <span className="alert-grow">{batchState.message}</span>
                <button
                  type="button"
                  className="mini-icon-btn"
                  onClick={() => setBatchState({ status: 'idle' })}
                  aria-label="Dismiss"
                >
                  <X size={16} />
                </button>
              </div>
            )}

            {batchState.status === 'cancelled' && (
              <div className="batch-done">
                <span className="alert-grow">Download cancelled.</span>
                <button
                  type="button"
                  className="mini-icon-btn"
                  onClick={() => setBatchState({ status: 'idle' })}
                  aria-label="Dismiss"
                >
                  <X size={16} />
                </button>
              </div>
            )}
          </section>
        )}

        {items.length > 0 ? (
          <section className="results-section" aria-label="Available authorized videos">
            <div className="select-all-bar">
              <label className="select-all-label">
                <input
                  type="checkbox"
                  checked={allSelected}
                  onChange={handleToggleSelectAll}
                />
                <span className="checkbox-custom" aria-hidden="true" />
                <div>
                  <strong>{allSelected ? 'Deselect All' : 'Select All'}</strong>
                  <div className="small-text">
                    {selectedCount} of {items.length} selected
                    {selectedKnownBytes > 0 ? ` · ${formatBytes(selectedKnownBytes)}` : ''}
                  </div>
                </div>
              </label>
              <button
                type="button"
                className="text-btn muted"
                onClick={() => setItems([])}
              >
                Clear List
              </button>
            </div>

            <div className="reel-list">
              {items.map((item) => (
                <ReelCard
                  key={item.id}
                  item={item}
                  isBatchBusy={isBatchBusy}
                  onToggleSelect={handleToggleSelect}
                  onDownloadOne={handleDownloadOne}
                  onRemove={handleRemoveItem}
                />
              ))}
            </div>
          </section>
        ) : (
          !limitation &&
          probeErrors.length === 0 && (
            <section className="empty-state">
              <div className="empty-illustration" aria-hidden="true">
                <div className="empty-card back" />
                <div className="empty-card front">
                  <span className="empty-play" />
                </div>
                <div className="empty-badge">
                  <Download size={18} />
                </div>
              </div>
              <h2>
                {mode === 'profile'
                  ? 'Ready to fetch authorized Reels'
                  : 'Add multiple Reel or video links'}
              </h2>
              <p>
                {mode === 'profile'
                  ? 'Paste an Instagram profile URL above and connect your secure backend or official Meta Graph API token.'
                  : 'Paste multiple Instagram Reel URLs (with backend/API connected) or direct CORS-enabled HTTPS video links.'}
              </p>
            </section>
          )
        )}

        <footer className="app-footer">
          No API keys embedded · Secure HTTPS backend · Official access only
        </footer>
      </main>

      {items.length > 0 && (
        <div className="sticky-bar">
          <div className="sticky-inner">
            {selectedCount >= 2 ? (
              <>
                <button
                  type="button"
                  className="btn-primary flex-grow"
                  disabled={isBatchBusy || selectedCount === 0}
                  onClick={handleDownloadSelectedZip}
                >
                  <FolderArchive size={19} />
                  <span>Download Selected ({selectedCount}) · ZIP</span>
                </button>
                <button
                  type="button"
                  className="btn-outline"
                  disabled={isBatchBusy || selectedCount === 0}
                  onClick={handleDownloadSelectedSeparate}
                >
                  Separate
                </button>
              </>
            ) : (
              <button
                type="button"
                className="btn-primary full"
                disabled={isBatchBusy || selectedCount === 0}
                onClick={handleDownloadSelectedSeparate}
              >
                <Download size={19} />
                <span>Download Selected ({selectedCount})</span>
              </button>
            )}
          </div>
        </div>
      )}

      <ApiModal
        isOpen={apiModalOpen}
        authTab={authTab}
        onAuthTabChange={setAuthTab}
        backendState={backendState}
        backendUrlInput={backendUrlInput}
        backendTokenInput={backendTokenInput}
        onBackendUrlChange={setBackendUrlInput}
        onBackendTokenChange={setBackendTokenInput}
        onConnectBackend={handleConnectBackend}
        onDisconnectBackend={handleDisconnectBackend}
        graphState={graphState}
        graphHost={graphHost}
        graphTokenInput={graphTokenInput}
        graphIgUserIdInput={graphIgUserIdInput}
        onGraphHostChange={setGraphHost}
        onGraphTokenChange={setGraphTokenInput}
        onGraphIgUserIdChange={setGraphIgUserIdInput}
        onConnectGraph={handleConnectGraph}
        onDisconnectGraph={handleDisconnectGraph}
        onClose={() => setApiModalOpen(false)}
      />
    </div>
  );
}
