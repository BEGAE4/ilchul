import { getServerApiBaseUrl } from '@/shared/lib/api/serverApiBaseUrl';
import { NextRequest } from 'next/server';

// Local Next.js serves /api itself. Production Nginx routes this path to Spring.
export async function GET(request: NextRequest, context: { params: Promise<{ placeId: string }> }) {
  const { placeId } = await context.params;
  if (!/^\d+$/.test(placeId)) return new Response(null, { status: 404 });
  const base = getServerApiBaseUrl();
  if (!base) return new Response(null, { status: 502 });
  const upstream = new URL('/api/place/' + placeId + '/photo', base);
  if (request.nextUrl.searchParams.get('metadata') === 'true') upstream.searchParams.set('metadata', 'true');
  const response = await fetch(upstream, { cache: 'no-store', redirect: 'manual' });
  const headers = new Headers({ 'Cache-Control': 'no-store' });
  for (const key of ['content-type', 'location']) {
    const value = response.headers.get(key);
    if (value) headers.set(key, value);
  }
  return new Response(response.body, { status: response.status, headers });
}
