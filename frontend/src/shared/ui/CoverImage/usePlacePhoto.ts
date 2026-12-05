import { useEffect, useRef, useState } from 'react';

interface Picture {
  url: string;
  googleMapsUri?: string | null;
  authors: { displayName: string }[];
}

// Share a lookup while the same place is displayed in several cards on this page.
const visible = new Map<string, { request: Promise<Picture>; users: number }>();

function subscribe(path: string, receive: (picture: Picture) => void) {
  let entry = visible.get(path);
  if (!entry) {
    const request = fetch(path + '?metadata=true', { cache: 'no-store' }).then(response => {
      if (!response.ok) throw new Error('Place photo unavailable');
      return response.json() as Promise<Picture>;
    });
    entry = { request, users: 0 };
    visible.set(path, entry);
  }
  entry.users++;
  let active = true;
  entry.request.then(picture => { if (active) receive(picture); }).catch(() => {});
  return () => {
    active = false;
    if (--entry.users === 0) visible.delete(path);
  };
}

export function placePhotoPath(src?: string | null) {
  return src && /^\/api\/place\/\d+\/photo$/.test(src) ? src : null;
}

export function usePlacePhoto(path: string | null) {
  const container = useRef<HTMLDivElement>(null);
  const [result, setResult] = useState<{ path: string; picture: Picture } | null>(null);
  useEffect(() => {
    const element = container.current;
    if (!path || !element) return;
    let release: (() => void) | undefined;
    const load = () => {
      release = subscribe(path, picture => setResult({ path, picture }));
    };
    if (typeof IntersectionObserver === 'undefined') {
      load();
      return release;
    }
    const observer = new IntersectionObserver(entries => {
      if (entries.some(entry => entry.isIntersecting)) {
        observer.disconnect();
        load();
      }
    }, { rootMargin: '120px' });
    observer.observe(element);
    return () => { observer.disconnect(); release?.(); };
  }, [path]);
  return { container, picture: result && result.path === path ? result.picture : null };
}
