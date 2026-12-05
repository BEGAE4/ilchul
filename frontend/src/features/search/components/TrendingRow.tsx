import Link from 'next/link';
import { Heart } from 'lucide-react';
import { useState } from 'react';
import CoverImage from '@/shared/ui/CoverImage';
import { placePhotoPath, usePlacePhoto } from '@/shared/ui/CoverImage/usePlacePhoto';

interface TrendingRowProps {
  href: string;
  rank: number;
  title: string;
  image?: string | null;
  description: string;
  likes: number;
  tone: 'orange' | 'blue';
}

const badgeStyle = 'relative z-10 -ml-[14px] shrink-0 whitespace-nowrap rounded-full border border-gray-200 bg-white px-1.5 text-[12px] font-normal tracking-normal leading-4 text-[#5e5e5e] shadow-sm';

export function TrendingRow({ href, rank, title, image, description, likes, tone }: TrendingRowProps) {
  const path = placePhotoPath(image);
  const { container, picture } = usePlacePhoto(path);
  const [failedUrl, setFailedUrl] = useState<string>();
  const photo = picture && picture.url !== failedUrl ? picture : null;
  const source = photo?.googleMapsUri?.startsWith('https://') ? photo.googleMapsUri : null;
  const rankColor = rank > 3 ? 'bg-gray-100 text-gray-500' :
    tone === 'orange' ? 'bg-accent-500 text-white' : 'bg-primary-500 text-white';

  return (
    <div className="relative grid grid-cols-[1.5rem_2.5rem_minmax(0,1fr)_auto] items-center gap-x-2.5 rounded-xl p-2 hover:bg-gray-50">
      <span className={'flex h-6 w-6 items-center justify-center rounded-full text-[10px] font-bold ' + rankColor}>
        {rank}
      </span>
      <div ref={container} className="relative h-10 w-10 self-start overflow-hidden rounded-lg">
        {photo ? (
          // Google supplies this image directly; the badge links to the individual source photo.
          // eslint-disable-next-line @next/next/no-img-element
          <img src={photo.url} alt={title} width={40} height={40} className="h-full w-full object-cover"
            onError={() => setFailedUrl(photo.url)} />
        ) : (
          <CoverImage src={path ? null : image} alt={title} seed={href} size="xs" sizes="40px" />
        )}
      </div>
      <div className="min-w-0">
        <div className="flex items-start gap-2">
          {photo && (source ? (
            <a href={source} target="_blank" rel="noopener noreferrer" translate="no"
              aria-label={title + ' 사진 원본 보기 (Google Maps, 새 창)'} className={badgeStyle}>
              Google Maps
            </a>
          ) : (
            <span translate="no" className={badgeStyle}>Google Maps</span>
          ))}
          <Link href={href} prefetch={false}
            className="min-w-0 text-sm font-bold leading-5 after:absolute after:inset-0 after:rounded-xl focus-visible:after:outline">
            <span className="line-clamp-2 break-words">{title}</span>
          </Link>
        </div>
        <p className="mt-0.5 break-words text-[11px] text-gray-400">{description}</p>
        {photo && !source && photo.authors.length > 0 && (
          <p className="break-words text-xs text-[#5e5e5e]">{photo.authors.map(a => a.displayName).join(' · ')}</p>
        )}
      </div>
      <span className="flex items-center gap-1 whitespace-nowrap text-[11px] text-gray-400">
        <Heart size={12} className="fill-gray-300 text-gray-300" />{likes.toLocaleString()}
      </span>
    </div>
  );
}
