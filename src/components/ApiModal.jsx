import React, { useState } from 'react';
import {
  CheckCircle2,
  Eye,
  EyeOff,
  Server,
  KeyRound,
  Link2Off,
  ShieldCheck,
  X,
  AlertCircle,
} from 'lucide-react';

export function ApiModal({
  isOpen,
  authTab,
  onAuthTabChange,
  backendState,
  backendUrlInput,
  backendTokenInput,
  onBackendUrlChange,
  onBackendTokenChange,
  onConnectBackend,
  onDisconnectBackend,
  graphState,
  graphHost,
  graphTokenInput,
  graphIgUserIdInput,
  onGraphHostChange,
  onGraphTokenChange,
  onGraphIgUserIdChange,
  onConnectGraph,
  onDisconnectGraph,
  onClose,
}) {
  const [showSecret, setShowSecret] = useState(false);

  if (!isOpen) return null;

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="api-modal-title">
      <div className="modal-sheet">
        <div className="modal-header">
          <div className="modal-title-wrap">
            <span className="icon-badge">
              <ShieldCheck size={18} />
            </span>
            <h2 id="api-modal-title">Authorized API &amp; Backend</h2>
          </div>
          <button
            type="button"
            className="icon-btn"
            onClick={onClose}
            aria-label="Close modal"
          >
            <X size={20} />
          </button>
        </div>

        <div className="segmented-control" role="tablist" aria-label="Authorization method">
          <button
            type="button"
            role="tab"
            aria-selected={authTab === 'backend'}
            className={`seg-btn ${authTab === 'backend' ? 'active' : ''}`}
            onClick={() => onAuthTabChange('backend')}
          >
            <Server size={16} />
            <span>Secure Backend</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={authTab === 'graph'}
            className={`seg-btn ${authTab === 'graph' ? 'active' : ''}`}
            onClick={() => onAuthTabChange('graph')}
          >
            <KeyRound size={16} />
            <span>Graph API</span>
          </button>
        </div>

        {authTab === 'backend' ? (
          <div className="modal-body">
            <p className="muted-copy">
              Recommended for GitHub Pages. Connect your own HTTPS backend that stores Meta App Secrets and OAuth tokens server-side.
            </p>

            {backendState.status === 'connected' && (
              <div className="inline-alert success">
                <CheckCircle2 size={18} />
                <div>
                  <strong>
                    {backendState.data.username
                      ? `Authorized for @${backendState.data.username}`
                      : 'Connected to secure backend'}
                  </strong>
                  <div className="small-text">{backendState.data.baseUrl}</div>
                </div>
              </div>
            )}

            {backendState.status === 'error' && (
              <div className="inline-alert error">
                <AlertCircle size={18} />
                <span>{backendState.error}</span>
              </div>
            )}

            <label className="field-label" htmlFor="backend-url">
              Authorized Backend URL (HTTPS)
            </label>
            <input
              id="backend-url"
              type="url"
              className="text-input"
              placeholder="https://api.yourdomain.com"
              value={backendUrlInput}
              onChange={(e) => onBackendUrlChange(e.target.value)}
            />

            <label className="field-label" htmlFor="backend-token">
              Session Bearer Token (optional)
            </label>
            <div className="input-with-toggle">
              <input
                id="backend-token"
                type={showSecret ? 'text' : 'password'}
                className="text-input"
                placeholder="Kept in memory only"
                value={backendTokenInput}
                onChange={(e) => onBackendTokenChange(e.target.value)}
              />
              <button
                type="button"
                className="toggle-vis-btn"
                onClick={() => setShowSecret((prev) => !prev)}
                aria-label="Toggle token visibility"
              >
                {showSecret ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </div>

            <p className="hint-copy">
              Endpoints: GET /api/status · POST /api/profile-reels · POST /api/resolve-urls
            </p>

            <button
              type="button"
              className="btn-primary full"
              disabled={backendState.status === 'verifying' || !backendUrlInput.trim()}
              onClick={onConnectBackend}
            >
              {backendState.status === 'verifying' ? 'Verifying…' : 'Verify & Connect'}
            </button>

            {backendState.status === 'connected' && (
              <button
                type="button"
                className="btn-outline full"
                onClick={onDisconnectBackend}
              >
                <Link2Off size={17} />
                <span>Disconnect Backend</span>
              </button>
            )}
          </div>
        ) : (
          <div className="modal-body">
            <p className="muted-copy">
              For creators testing their own short-lived official Meta Graph API token. Kept strictly in memory — never saved to browser storage.
            </p>

            {graphState.status === 'connected' && (
              <div className="inline-alert success">
                <CheckCircle2 size={18} />
                <div>
                  <strong>Connected as @{graphState.data.username}</strong>
                  <div className="small-text">
                    {graphState.data.hostKey === 'instagram'
                      ? 'graph.instagram.com'
                      : 'graph.facebook.com'}
                    {graphState.data.accountType ? ` · ${graphState.data.accountType}` : ''}
                  </div>
                </div>
              </div>
            )}

            {graphState.status === 'error' && (
              <div className="inline-alert error">
                <AlertCircle size={18} />
                <span>{graphState.error}</span>
              </div>
            )}

            <div className="chip-row">
              <button
                type="button"
                className={`chip-btn ${graphHost === 'instagram' ? 'active' : ''}`}
                onClick={() => onGraphHostChange('instagram')}
              >
                graph.instagram.com
              </button>
              <button
                type="button"
                className={`chip-btn ${graphHost === 'facebook' ? 'active' : ''}`}
                onClick={() => onGraphHostChange('facebook')}
              >
                graph.facebook.com
              </button>
            </div>

            <label className="field-label" htmlFor="graph-token">
              User Access Token
            </label>
            <div className="input-with-toggle">
              <input
                id="graph-token"
                type={showSecret ? 'text' : 'password'}
                className="text-input"
                placeholder="Paste your official Graph API token"
                value={graphTokenInput}
                onChange={(e) => onGraphTokenChange(e.target.value)}
              />
              <button
                type="button"
                className="toggle-vis-btn"
                onClick={() => setShowSecret((prev) => !prev)}
                aria-label="Toggle token visibility"
              >
                {showSecret ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </div>

            {graphHost === 'facebook' && (
              <>
                <label className="field-label" htmlFor="ig-user-id">
                  Instagram User ID (optional)
                </label>
                <input
                  id="ig-user-id"
                  type="text"
                  className="text-input"
                  placeholder="e.g. 17841400000000000"
                  value={graphIgUserIdInput}
                  onChange={(e) => onGraphIgUserIdChange(e.target.value)}
                />
              </>
            )}

            <button
              type="button"
              className="btn-primary full"
              disabled={graphState.status === 'verifying' || !graphTokenInput.trim()}
              onClick={onConnectGraph}
            >
              {graphState.status === 'verifying' ? 'Verifying…' : 'Verify & Connect'}
            </button>

            {graphState.status === 'connected' && (
              <button
                type="button"
                className="btn-outline full"
                onClick={onDisconnectGraph}
              >
                <Link2Off size={17} />
                <span>Disconnect Token</span>
              </button>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
