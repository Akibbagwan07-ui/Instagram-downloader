const RESERVED_INSTAGRAM_PATHS = new Set([
  'reel',
  'reels',
  'p',
  'tv',
  'stories',
  'explore',
  'accounts',
  'direct',
  'about',
  'developer',
  'legal',
  'privacy',
  'terms',
  'help',
  'session',
  'directory',
  'audio',
  'ar',
  's',
  'share',
]);

const USERNAME_REGEX = /^[A-Za-z0-9._]{1,30}$/;
const SHORTCODE_REGEX = /^[A-Za-z0-9_-]{5,32}$/;

function isInstagramHost(host) {
  return (
    host === 'instagram.com' ||
    host === 'www.instagram.com' ||
    host === 'm.instagram.com' ||
    host === 'instagr.am'
  );
}

function isDisallowedPrivateHost(host) {
  if (
    host === 'localhost' ||
    host.endsWith('.local') ||
    host === '::1' ||
    host === '[::1]'
  ) {
    return true;
  }
  const match = host.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (!match) return false;
  const a = Number(match[1]);
  const b = Number(match[2]);
  return (
    a === 127 ||
    a === 10 ||
    a === 0 ||
    (a === 169 && b === 254) ||
    (a === 172 && b >= 16 && b <= 31) ||
    (a === 192 && b === 168)
  );
}

export function parseInstagramProfile(rawInput) {
  const trimmed = (rawInput || '').trim();
  if (!trimmed) {
    return { valid: false, reason: 'Enter an Instagram profile URL or @username.' };
  }

  if (!trimmed.includes('/') && !trimmed.includes(':')) {
    const handle = trimmed.replace(/^@/, '').trim();
    if (USERNAME_REGEX.test(handle)) {
      const normalized = handle.toLowerCase();
      return {
        valid: true,
        username: normalized,
        canonicalUrl: `https://www.instagram.com/${normalized}/`,
      };
    }
    return {
      valid: false,
      reason: 'Enter a valid Instagram username (letters, numbers, periods, or underscores).',
    };
  }

  const withScheme = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  let parsed;
  try {
    parsed = new URL(withScheme);
  } catch {
    return { valid: false, reason: 'Enter a valid Instagram profile URL.' };
  }

  if (parsed.username || parsed.password) {
    return { valid: false, reason: 'Profile URL must not include embedded credentials.' };
  }

  const host = parsed.hostname.toLowerCase();
  if (!isInstagramHost(host)) {
    return {
      valid: false,
      reason: 'Only instagram.com profile URLs are supported here. Use Direct URLs for other links.',
    };
  }

  const segments = parsed.pathname.split('/').filter(Boolean);
  if (segments.length === 0) {
    return { valid: false, reason: 'Include a username in the URL, e.g. instagram.com/username/' };
  }

  const first = segments[0].toLowerCase();
  if (RESERVED_INSTAGRAM_PATHS.has(first)) {
    return {
      valid: false,
      reason: `This looks like an Instagram ${first} link, not a profile URL. Paste it in the Direct URLs tab instead.`,
    };
  }

  if (!USERNAME_REGEX.test(first)) {
    return { valid: false, reason: 'Could not read a valid username from that profile URL.' };
  }

  return {
    valid: true,
    username: first,
    canonicalUrl: `https://www.instagram.com/${first}/`,
  };
}

export function validateBackendBaseUrl(rawInput) {
  const trimmed = (rawInput || '').trim().replace(/\/+$/, '');
  if (!trimmed) {
    return { valid: false, reason: 'Enter your authorized backend HTTPS URL.' };
  }
  if (!/^https:\/\//i.test(trimmed)) {
    return {
      valid: false,
      reason: 'Backend URL must use HTTPS (https://) to protect authorization tokens.',
    };
  }

  let parsed;
  try {
    parsed = new URL(trimmed);
  } catch {
    return { valid: false, reason: 'Malformed backend URL.' };
  }

  if (parsed.username || parsed.password) {
    return { valid: false, reason: 'Backend URL must not include embedded credentials.' };
  }

  const host = parsed.hostname.toLowerCase();
  if (!host || !host.includes('.')) {
    return { valid: false, reason: 'Enter a valid public domain for your backend.' };
  }

  if (isDisallowedPrivateHost(host)) {
    return {
      valid: false,
      reason: 'Private, loopback, or link-local addresses are not allowed.',
    };
  }

  const path = parsed.pathname.replace(/\/+$/, '');
  return {
    valid: true,
    baseUrl: `${parsed.origin}${path}`,
    host,
  };
}

export function extractUrlsFromMultiline(rawInput) {
  if (!rawInput) return [];
  const parts = rawInput
    .split(/[\r\n,\s]+/)
    .map((s) => s.trim().replace(/[)\]>;"']+$/, ''))
    .filter(Boolean);
  return Array.from(new Set(parts));
}

export function extractInstagramShortcode(rawUrl) {
  try {
    const parsed = new URL((rawUrl || '').trim());
    if (!isInstagramHost(parsed.hostname.toLowerCase())) return null;
    const segments = parsed.pathname.split('/').filter(Boolean);
    if (segments.length >= 2) {
      const kind = segments[0].toLowerCase();
      const code = segments[1];
      if ((kind === 'reel' || kind === 'reels' || kind === 'p' || kind === 'tv') && SHORTCODE_REGEX.test(code)) {
        return code;
      }
    }
    return null;
  } catch {
    return null;
  }
}

export function classifyDirectUrl(rawUrl) {
  const trimmed = (rawUrl || '').trim();
  if (!trimmed) {
    return { type: 'invalid', url: rawUrl, reason: 'Empty URL.' };
  }
  if (/^http:\/\//i.test(trimmed)) {
    return {
      type: 'insecure',
      url: trimmed,
      reason: 'Only HTTPS URLs are allowed. Replace http:// with https:// if the host supports it.',
    };
  }
  if (!/^https:\/\//i.test(trimmed)) {
    return { type: 'invalid', url: trimmed, reason: 'URL must start with https://' };
  }

  let parsed;
  try {
    parsed = new URL(trimmed);
  } catch {
    return { type: 'invalid', url: trimmed, reason: 'Malformed URL syntax.' };
  }

  if (parsed.username || parsed.password) {
    return { type: 'invalid', url: trimmed, reason: 'URL must not include embedded credentials.' };
  }

  const host = parsed.hostname.toLowerCase();
  if (!host || !host.includes('.')) {
    return { type: 'invalid', url: trimmed, reason: 'Missing valid domain name.' };
  }

  if (isInstagramHost(host)) {
    const path = parsed.pathname.toLowerCase();
    let kind = 'page';
    if (path.startsWith('/reel')) kind = 'Reel';
    else if (path.startsWith('/p/')) kind = 'post';
    else if (path.startsWith('/stories/')) kind = 'story';
    else if (path.startsWith('/tv/')) kind = 'video';
    return {
      type: 'instagram',
      url: trimmed,
      kind,
      shortcode: extractInstagramShortcode(trimmed),
    };
  }

  return {
    type: 'https',
    url: trimmed,
    host: host.replace(/^www\./, ''),
  };
}

export function sanitizeFilename(rawName, fallbackExt = 'mp4') {
  const cleaned = (rawName || '')
    .split('?')[0]
    .split('#')[0]
    .split('/')
    .pop()
    .replace(/[^A-Za-z0-9._-]/g, '_')
    .replace(/_+/g, '_')
    .replace(/^[_.]+|[_.]+$/g, '');

  const base = cleaned || `reel_${Date.now()}`;
  const safeExt = (fallbackExt || 'mp4').replace(/^\./, '').toLowerCase();
  const hasKnownExt = /\.(mp4|mov|webm|m4v|3gp)$/i.test(base);
  const full = hasKnownExt ? base : `${base}.${safeExt}`;
  if (full.length > 96) {
    const ext = full.split('.').pop();
    return `${full.slice(0, 90 - ext.length)}.${ext}`;
  }
  return full;
}

export function extensionForMime(mimeType) {
  const clean = (mimeType || '').split(';')[0].trim().toLowerCase();
  if (clean === 'video/webm') return 'webm';
  if (clean === 'video/quicktime') return 'mov';
  if (clean === 'video/x-m4v') return 'm4v';
  if (clean === 'video/3gpp') return '3gp';
  return 'mp4';
}

export function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes <= 0) return 'Unknown size';
  const kb = 1024;
  const mb = kb * 1024;
  const gb = mb * 1024;
  if (bytes >= gb) return `${(bytes / gb).toFixed(2)} GB`;
  if (bytes >= mb) return `${(bytes / mb).toFixed(1)} MB`;
  if (bytes >= kb) return `${Math.round(bytes / kb)} KB`;
  return `${bytes} B`;
}

export function isSafeHttpUrl(url) {
  try {
    const parsed = new URL(url);
    return parsed.protocol === 'https:';
  } catch {
    return false;
  }
}
