import JSZip from 'jszip';
import { sanitizeFilename } from '../utils/urlValidator.js';

function triggerBrowserDownload(blob, filename) {
  const objectUrl = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = objectUrl;
  link.download = filename;
  link.rel = 'noopener';
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(objectUrl), 10_000);
}

function uniqueEntryName(rawName, used) {
  const clean = sanitizeFilename(rawName, 'mp4');
  if (!used.has(clean)) {
    used.add(clean);
    return clean;
  }
  const dot = clean.lastIndexOf('.');
  const stem = dot > 0 ? clean.slice(0, dot) : clean;
  const ext = dot > 0 ? clean.slice(dot) : '';
  let i = 2;
  while (used.has(`${stem}_${i}${ext}`)) i += 1;
  const candidate = `${stem}_${i}${ext}`;
  used.add(candidate);
  return candidate;
}

async function fetchVideoBlobWithProgress(item, onProgress, signal) {
  let response;
  try {
    response = await fetch(item.mediaUrl, { signal, mode: 'cors' });
  } catch (err) {
    if (err.name === 'AbortError') throw err;
    throw new Error('Blocked by CORS or network error. Ensure the host permits HTTPS cross-origin downloads.');
  }

  if (!response.ok) {
    throw new Error(`HTTP ${response.status} while downloading video.`);
  }

  const contentType = (response.headers.get('content-type') || '').toLowerCase();
  if (contentType.startsWith('text/html')) {
    throw new Error('Server returned an HTML webpage instead of video data.');
  }

  const totalBytes = Number(response.headers.get('content-length')) || item.contentLengthBytes || -1;

  if (!response.body) {
    const blob = await response.blob();
    if (blob.size <= 0) throw new Error('Downloaded file was empty (0 bytes).');
    onProgress?.(blob.size, blob.size);
    return blob;
  }

  const reader = response.body.getReader();
  const chunks = [];
  let received = 0;
  let lastEmit = 0;

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    chunks.push(value);
    received += value.byteLength;
    const now = performance.now();
    if (now - lastEmit > 80) {
      lastEmit = now;
      onProgress?.(received, totalBytes);
    }
  }

  if (received <= 0) {
    throw new Error('Downloaded file was empty (0 bytes).');
  }

  onProgress?.(received, totalBytes > 0 ? totalBytes : received);
  return new Blob(chunks, { type: item.mimeType || 'video/mp4' });
}

export async function downloadSingleVideo(item, onProgress, signal) {
  const blob = await fetchVideoBlobWithProgress(item, onProgress, signal);
  const filename = sanitizeFilename(item.filename, 'mp4');
  triggerBrowserDownload(blob, filename);
  return { filename, bytesWritten: blob.size };
}

export async function downloadSelectedAsZip(items, onItemStatus, onProgress, signal) {
  if (!items.length) {
    throw new Error('Select at least one video first.');
  }

  const zip = new JSZip();
  const usedNames = new Set();
  const failed = [];
  const succeededIds = [];
  let totalBytes = 0;

  for (let i = 0; i < items.length; i += 1) {
    const item = items[i];
    if (signal?.aborted) {
      const abortErr = new Error('Download cancelled.');
      abortErr.name = 'AbortError';
      throw abortErr;
    }

    onItemStatus(item.id, { status: 'downloading', bytesDownloaded: 0, progress: 0, errorMessage: null });
    onProgress({
      currentIndex: i + 1,
      totalCount: items.length,
      currentTitle: item.title,
      overallProgress: i / items.length,
      bytesDownloaded: 0,
      totalBytes: item.contentLengthBytes,
    });

    try {
      const blob = await fetchVideoBlobWithProgress(
        item,
        (received, total) => {
          const itemFrac = total > 0 ? Math.min(1, received / total) : 0.45;
          onItemStatus(item.id, {
            status: 'downloading',
            bytesDownloaded: received,
            progress: total > 0 ? itemFrac : -1,
            errorMessage: null,
          });
          onProgress({
            currentIndex: i + 1,
            totalCount: items.length,
            currentTitle: item.title,
            overallProgress: (i + itemFrac) / items.length,
            bytesDownloaded: received,
            totalBytes: total,
          });
        },
        signal
      );

      const entryName = uniqueEntryName(item.filename, usedNames);
      zip.file(entryName, blob, { compression: 'STORE' });
      totalBytes += blob.size;
      succeededIds.push({ id: item.id, bytes: blob.size });
    } catch (err) {
      if (err.name === 'AbortError') {
        onItemStatus(item.id, { status: 'idle', progress: 0, errorMessage: null });
        throw err;
      }
      const message = err.message || 'Download failed.';
      failed.push({ title: item.title, reason: message });
      onItemStatus(item.id, { status: 'error', progress: 0, errorMessage: message });
    }
  }

  if (succeededIds.length === 0) {
    throw new Error(failed[0]?.reason || 'All selected videos failed to download.');
  }

  if (failed.length > 0) {
    const lines = [
      'ReelGrab ZIP Report',
      `Succeeded: ${succeededIds.length}`,
      `Failed: ${failed.length}`,
      '',
      ...failed.map((f) => `- ${f.title}: ${f.reason}`),
    ];
    zip.file('FAILED_DOWNLOADS.txt', lines.join('\n'));
  }

  onProgress({
    currentIndex: items.length,
    totalCount: items.length,
    currentTitle: 'Finalizing ZIP archive…',
    overallProgress: 0.98,
    bytesDownloaded: totalBytes,
    totalBytes,
  });

  const zipBlob = await zip.generateAsync({ type: 'blob', compression: 'STORE' });
  const stamp = new Date().toISOString().replace(/[-:T]/g, '').slice(0, 15);
  const zipFilename = `ReelGrab_${stamp}.zip`;
  triggerBrowserDownload(zipBlob, zipFilename);

  succeededIds.forEach(({ id, bytes }) => {
    onItemStatus(id, {
      status: 'zipped',
      bytesDownloaded: bytes,
      progress: 1,
      errorMessage: null,
    });
  });

  return {
    zipFilename,
    succeededCount: succeededIds.length,
    failedItems: failed,
    totalBytes: zipBlob.size,
  };
}
