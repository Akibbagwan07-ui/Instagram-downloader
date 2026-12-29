import React from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Download,
  Loader2,
  Play,
  RotateCcw,
  Trash2,
} from 'lucide-react';
import { formatBytes } from '../utils/urlValidator.js';

export function ReelCard({
  item,
  isBatchBusy,
  onToggleSelect,
  onDownloadOne,
  onRemove,
}) {
  const isDownloading = item.status === 'downloading';
  const isDone = item.status === 'done' || item.status === 'zipped';
  const isError = item.status === 'error';

  const badgeClass =
    item.sourceType === 'REEL' || item.sourceType === 'AUTHORIZED'
      ? 'pill pill-coral'
      : 'pill pill-neutral';

  const metaParts = [];
  if (item.contentLengthBytes > 0) metaParts.push(formatBytes(item.contentLengthBytes));
  if (item.timestamp) metaParts.push(item.timestamp);
  metaParts.push((item.mimeType || 'video/mp4').split('/').pop().toUpperCase());

  return (
    <article className={`reel-card ${item.selected ? 'selected' : ''}`}>
      <div className="reel-row">
        <label className="checkbox-hit" aria-label={`Select ${item.title}`}>
          <input
            type="checkbox"
            checked={item.selected}
            onChange={() => onToggleSelect(item.id)}
          />
          <span className="checkbox-custom" aria-hidden="true" />
        </label>

        <div className="thumb-box" onClick={() => onToggleSelect(item.id)}>
          {item.thumbnailUrl ? (
            <img
              src={item.thumbnailUrl}
              alt={`Thumbnail for ${item.title}`}
              loading="lazy"
            />
          ) : (
            <Play size={22} className="thumb-play-icon" />
          )}
        </div>

        <div className="reel-meta" onClick={() => onToggleSelect(item.id)}>
          <div className="reel-meta-top">
            <span className={badgeClass}>{item.sourceType}</span>
            <span className="host-label">{item.sourceHost}</span>
          </div>
          <h3 className="reel-title">{item.title}</h3>
          <p className="reel-sub">{metaParts.join(' · ')}</p>
        </div>

        <div className="reel-action">
          {isDownloading ? (
            <span className="status-icon-box" aria-label="Downloading">
              <Loader2 size={20} className="spin coral-text" />
            </span>
          ) : isDone ? (
            <span className="status-icon-box" aria-label="Downloaded">
              <CheckCircle2 size={22} className="success-text" />
            </span>
          ) : isError ? (
            <button
              type="button"
              className="icon-btn error-text"
              disabled={isBatchBusy}
              onClick={() => onDownloadOne(item.id)}
              aria-label={`Retry downloading ${item.title}`}
            >
              <RotateCcw size={19} />
            </button>
          ) : (
            <button
              type="button"
              className="icon-btn"
              disabled={isBatchBusy}
              onClick={() => onDownloadOne(item.id)}
              aria-label={`Download ${item.title}`}
            >
              <Download size={20} />
            </button>
          )}
        </div>
      </div>

      {isDownloading && (
        <div className="inline-progress">
          <div className="progress-track">
            <div
              className={`progress-fill ${item.progress < 0 ? 'indeterminate' : ''}`}
              style={item.progress >= 0 ? { width: `${Math.round(item.progress * 100)}%` } : undefined}
            />
          </div>
          <span className="small-text">
            {item.contentLengthBytes > 0
              ? `${formatBytes(item.bytesDownloaded)} / ${formatBytes(item.contentLengthBytes)}`
              : `Downloading ${formatBytes(item.bytesDownloaded)}…`}
          </span>
        </div>
      )}

      {isDone && (
        <div className="inline-alert success compact">
          <CheckCircle2 size={15} />
          <span>
            {item.status === 'zipped'
              ? `Included in ZIP · ${formatBytes(item.bytesDownloaded)}`
              : `Downloaded · ${formatBytes(item.bytesDownloaded)}`}
          </span>
        </div>
      )}

      {isError && (
        <div className="inline-alert error compact">
          <AlertCircle size={15} />
          <span className="alert-grow">{item.errorMessage || 'Download failed.'}</span>
          <button
            type="button"
            className="mini-icon-btn"
            onClick={() => onRemove(item.id)}
            aria-label={`Remove ${item.title}`}
          >
            <Trash2 size={15} />
          </button>
        </div>
      )}
    </article>
  );
}
