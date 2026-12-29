import {
  classifyDirectUrl,
  extensionForMime,
  isSafeHttpUrl,
  sanitizeFilename,
  validateBackendBaseUrl,
} from '../utils/urlValidator.js';

const GRAPH_HOSTS = {
  instagram: 'https://graph.instagram.com',
  facebook: 'https://graph.facebook.com/v21.0',
};

function authHeaders(sessionToken) {
  const headers = { Accept: 'application/json' };
  if (sessionToken && sessionToken.trim()) {
    headers.Authorization = `Bearer ${sessionToken.trim()}`;
  }
  return headers;
}

async function parseError(response, fallbackLabel) {
  try {
    const data = await response.json();
    const message = data?.error?.message || data?.error || data?.message;
    if (message) return `${fallbackLabel} (${response.status}): ${message}`;
  } catch {
    // Non-JSON error body
  }
  if (response.status === 401) return `${fallbackLabel} (401): Invalid or expired authorization token.`;
  if (response.status === 403) return `${fallbackLabel} (403): Access forbidden for this account or resource.`;
  if (response.status === 404) return `${fallbackLabel} (404): Requested endpoint was not found.`;
  return `${fallbackLabel} returned HTTP ${response.status}.`;
}

function normalizeBackendItems(rawItems) {
  if (!Array.isArray(rawItems)) return [];
  const items = [];
  rawItems.forEach((obj, idx) => {
    const mediaUrl = String(obj?.mediaUrl || '').trim();
    if (!isSafeHttpUrl(mediaUrl)) return;
    const id = String(obj?.id || `backend_${idx}`).trim();
    const mimeType = String(obj?.mimeType || 'video/mp4').trim();
    const ext = extensionForMime(mimeType);
    const title = String(obj?.title || obj?.caption || `Authorized Reel ${id}`)
      .split('\n')
      .find((line) => line.trim())
      ?.trim()
      .slice(0, 80) || `Authorized Reel ${id}`;
    const host = (() => {
      try {
        return new URL(mediaUrl).hostname.replace(/^www\./, '');
      } catch {
        return 'authorized CDN';
      }
    })();

    items.push({
      id: `bk_${id}`,
      title,
      mediaUrl,
      filename: sanitizeFilename(obj?.filename || `reel_${id}.${ext}`, ext),
      sourceHost: host,
      sourceType: 'AUTHORIZED',
      mimeType,
      contentLengthBytes: Number(obj?.contentLengthBytes) > 0 ? Number(obj.contentLengthBytes) : -1,
      timestamp: obj?.timestamp ? String(obj.timestamp).slice(0, 10) : null,
      thumbnailUrl: isSafeHttpUrl(obj?.thumbnailUrl) ? String(obj.thumbnailUrl).trim() : null,
      permalink: isSafeHttpUrl(obj?.permalink) ? String(obj.permalink).trim() : null,
      selected: true,
      status: 'idle',
      progress: 0,
      bytesDownloaded: 0,
      errorMessage: null,
    });
  });
  return items;
}

export async function verifyBackend(rawBaseUrl, sessionToken) {
  const validated = validateBackendBaseUrl(rawBaseUrl);
  if (!validated.valid) {
    throw new Error(validated.reason);
  }
  const response = await fetch(`${validated.baseUrl}/api/status`, {
    method: 'GET',
    headers: authHeaders(sessionToken),
  });
  if (!response.ok) {
    throw new Error(await parseError(response, 'Backend'));
  }
  const data = await response.json();
  return {
    baseUrl: validated.baseUrl,
    username: data?.username ? String(data.username).trim() : null,
    accountType: data?.accountType ? String(data.accountType).trim() : null,
    authorized: Boolean(data?.authorized),
    sessionToken: sessionToken?.trim() || null,
  };
}

export async function fetchProfileReelsFromBackend(backend, profileUrl, username) {
  const response = await fetch(`${backend.baseUrl}/api/profile-reels`, {
    method: 'POST',
    headers: {
      ...authHeaders(backend.sessionToken),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ profileUrl, username }),
  });
  if (!response.ok) {
    throw new Error(await parseError(response, 'Backend'));
  }
  const data = await response.json();
  return normalizeBackendItems(data?.items);
}

export async function resolveUrlsViaBackend(backend, urls) {
  const response = await fetch(`${backend.baseUrl}/api/resolve-urls`, {
    method: 'POST',
    headers: {
      ...authHeaders(backend.sessionToken),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ urls }),
  });
  if (!response.ok) {
    throw new Error(await parseError(response, 'Backend'));
  }
  const data = await response.json();
  const items = normalizeBackendItems(data?.items);
  const errors = Array.isArray(data?.errors)
    ? data.errors
        .filter((e) => e?.url)
        .map((e) => ({
          url: String(e.url),
          reason: String(e.reason || 'Unauthorized or unavailable.'),
          isInstagramWebpage: classifyDirectUrl(String(e.url)).type === 'instagram',
        }))
    : [];
  return { items, errors };
}

export async function verifyGraphToken(hostKey, accessToken, igUserId = '') {
  const cleanToken = (accessToken || '').trim();
  if (!cleanToken) throw new Error('Paste a valid official Meta Graph API access token.');
  const baseUrl = GRAPH_HOSTS[hostKey] || GRAPH_HOSTS.instagram;
  const targetId = hostKey === 'facebook' && igUserId.trim() ? igUserId.trim() : 'me';
  const fields = hostKey === 'instagram' ? 'id,username,account_type' : 'id,username';

  const url = new URL(`${baseUrl}/${targetId}`);
  url.searchParams.set('fields', fields);
  url.searchParams.set('access_token', cleanToken);

  const response = await fetch(url.toString(), {
    method: 'GET',
    headers: { Accept: 'application/json' },
  });
  if (!response.ok) {
    throw new Error(await parseError(response, 'Meta Graph API'));
  }
  const data = await response.json();
  if (!data?.id) {
    throw new Error('Token verified without an Instagram user ID. For graph.facebook.com, enter your Instagram Business/Creator User ID.');
  }
  return {
    hostKey,
    userId: String(data.id),
    username: data.username ? String(data.username) : String(data.id),
    accountType: data.account_type ? String(data.account_type) : null,
    accessToken: cleanToken,
  };
}

export async function fetchAuthorizedGraphReels(connection, maxPages = 4) {
  const baseUrl = GRAPH_HOSTS[connection.hostKey] || GRAPH_HOSTS.instagram;
  const initialUrl = new URL(`${baseUrl}/${connection.userId}/media`);
  initialUrl.searchParams.set(
    'fields',
    'id,caption,media_type,media_product_type,media_url,thumbnail_url,permalink,timestamp'
  );
  initialUrl.searchParams.set('limit', '50');
  initialUrl.searchParams.set('access_token', connection.accessToken);

  let nextUrl = initialUrl.toString();
  let pageCount = 0;
  const items = [];

  while (nextUrl && pageCount < maxPages) {
    const parsedHost = new URL(nextUrl).hostname.toLowerCase();
    if (parsedHost !== 'graph.instagram.com' && parsedHost !== 'graph.facebook.com') {
      throw new Error('Refused unexpected pagination host from API response.');
    }

    const response = await fetch(nextUrl, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    if (!response.ok) {
      throw new Error(await parseError(response, 'Meta Graph API'));
    }
    const data = await response.json();
    const list = Array.isArray(data?.data) ? data.data : [];

    list.forEach((obj, idx) => {
      const mediaType = String(obj?.media_type || '').toUpperCase();
      const productType = String(obj?.media_product_type || '').toUpperCase();
      const mediaUrl = String(obj?.media_url || '').trim();
      if ((mediaType !== 'VIDEO' && productType !== 'REELS') || !isSafeHttpUrl(mediaUrl)) {
        return;
      }
      const id = String(obj?.id || `reel_${idx}`);
      const title =
        String(obj?.caption || '')
          .split('\n')
          .find((l) => l.trim())
          ?.trim()
          .slice(0, 72) || (productType === 'REELS' ? `Reel ${id}` : `Video ${id}`);
      const host = (() => {
        try {
          return new URL(mediaUrl).hostname.replace(/^www\./, '');
        } catch {
          return 'instagram CDN';
        }
      })();

      items.push({
        id: `ig_${id}`,
        title,
        mediaUrl,
        filename: sanitizeFilename(`reel_${id}.mp4`, 'mp4'),
        sourceHost: host,
        sourceType: productType === 'REELS' ? 'REEL' : 'VIDEO',
        mimeType: 'video/mp4',
        contentLengthBytes: -1,
        timestamp: obj?.timestamp ? String(obj.timestamp).slice(0, 10) : null,
        thumbnailUrl: isSafeHttpUrl(obj?.thumbnail_url) ? String(obj.thumbnail_url).trim() : null,
        permalink: isSafeHttpUrl(obj?.permalink) ? String(obj.permalink).trim() : null,
        selected: true,
        status: 'idle',
        progress: 0,
        bytesDownloaded: 0,
        errorMessage: null,
      });
    });

    nextUrl = data?.paging?.next ? String(data.paging.next) : null;
    pageCount += 1;
  }

  return items;
}

export async function probeDirectVideoUrl(rawUrl) {
  const classified = classifyDirectUrl(rawUrl);
  if (classified.type === 'instagram') {
    return {
      ok: false,
      error: {
        url: classified.url,
        reason: `Instagram ${classified.kind} webpage links require an authorized backend or Meta Graph API connection. ReelGrab never bypasses login or access controls.`,
        isInstagramWebpage: true,
      },
    };
  }
  if (classified.type === 'insecure' || classified.type === 'invalid') {
    return {
      ok: false,
      error: { url: rawUrl, reason: classified.reason, isInstagramWebpage: false },
    };
  }

  let contentType = '';
  let contentLength = -1;
  let contentDisposition = '';
  let resolvedUrl = classified.url;

  try {
    let response = await fetch(classified.url, { method: 'HEAD' });
    if (!response.ok) {
      response = await fetch(classified.url, {
        method: 'GET',
        headers: { Range: 'bytes=0-0' },
      });
    }
    if (!response.ok && response.status !== 206) {
      return {
        ok: false,
        error: {
          url: classified.url,
          reason: `Server returned HTTP ${response.status}.`,
          isInstagramWebpage: false,
        },
      };
    }
    contentType = response.headers.get('content-type') || '';
    contentDisposition = response.headers.get('content-disposition') || '';
    resolvedUrl = response.url || classified.url;
    const rangeTotal = response.headers.get('content-range')?.split('/').pop();
    const lenHeader = response.headers.get('content-length');
    const parsedLen = Number(rangeTotal || lenHeader);
    contentLength = Number.isFinite(parsedLen) && parsedLen > 0 ? parsedLen : -1;
  } catch {
    return {
      ok: false,
      error: {
        url: classified.url,
        reason:
          'Could not inspect this URL from the browser (often due to CORS restrictions or network error). Use a CORS-enabled HTTPS video URL or your authorized backend.',
        isInstagramWebpage: false,
      },
    };
  }

  const normalizedMime = contentType.split(';')[0].trim().toLowerCase();
  if (normalizedMime.startsWith('text/html') || normalizedMime.startsWith('application/xhtml')) {
    return {
      ok: false,
      error: {
        url: classified.url,
        reason: 'This URL points to a webpage (text/html), not a direct video file.',
        isInstagramWebpage: false,
      },
    };
  }

  const finalMime = normalizedMime.startsWith('video/') ? normalizedMime : 'video/mp4';
  const ext = extensionForMime(finalMime);
  const dispMatch = contentDisposition.match(/filename\*?=(?:UTF-8'')?"?([^";]+)"?/i);
  const rawName = dispMatch ? decodeURIComponent(dispMatch[1]) : resolvedUrl.split('?')[0].split('/').pop() || 'video';
  const filename = sanitizeFilename(rawName, ext);
  const title = filename.replace(/\.[^.]+$/, '').replace(/_/g, ' ') || classified.host;

  const idHash = Array.from(classified.url).reduce((acc, ch) => ((acc << 5) - acc + ch.charCodeAt(0)) | 0, 0);

  return {
    ok: true,
    item: {
      id: `url_${Math.abs(idHash).toString(16)}`,
      title,
      mediaUrl: resolvedUrl,
      filename,
      sourceHost: classified.host,
      sourceType: 'DIRECT',
      mimeType: finalMime,
      contentLengthBytes: contentLength,
      timestamp: null,
      thumbnailUrl: null,
      permalink: null,
      selected: true,
      status: 'idle',
      progress: 0,
      bytesDownloaded: 0,
      errorMessage: null,
    },
  };
}
