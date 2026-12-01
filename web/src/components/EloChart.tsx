import type { RatingPoint } from '../api/types';
import { formatShortDate } from '../app/format';
import { EmptyState } from './ui';

/** Elo over time as a simple SVG line chart. */
export function EloChart({ points, height = 180 }: { points: RatingPoint[]; height?: number }) {
  if (points.length < 2) return <EmptyState>Play rated games to see your Elo over time.</EmptyState>;
  const W = 600;
  const H = height;
  const pad = { l: 40, r: 10, t: 10, b: 22 };
  const ratings = points.map((p) => p.rating);
  let min = Math.floor(Math.min(...ratings) / 25) * 25;
  let max = Math.ceil(Math.max(...ratings) / 25) * 25;
  if (max - min < 50) {
    min -= 25;
    max += 25;
  }
  const x = (i: number) => pad.l + (i / (points.length - 1)) * (W - pad.l - pad.r);
  const y = (v: number) => pad.t + (1 - (v - min) / (max - min)) * (H - pad.t - pad.b);
  const path = points.map((p, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(p.rating).toFixed(1)}`).join(' ');
  const mid = Math.round((min + max) / 2);
  const last = points[points.length - 1];

  return (
    <svg viewBox={`0 0 ${W} ${H}`} className="h-auto w-full" role="img" aria-label={`Elo history, now ${Math.round(last.rating)}`}>
      {[min, mid, max].map((v) => (
        <g key={v}>
          <line x1={pad.l} x2={W - pad.r} y1={y(v)} y2={y(v)} stroke="#E3E6EB" strokeDasharray="3 3" />
          <text x={pad.l - 6} y={y(v) + 4} textAnchor="end" fontSize="11" fill="#6B7280">
            {v}
          </text>
        </g>
      ))}
      <path d={`${path} L${x(points.length - 1)},${H - pad.b} L${pad.l},${H - pad.b} Z`} fill="#2F4FD8" opacity="0.08" />
      <path d={path} fill="none" stroke="#2F4FD8" strokeWidth="2" strokeLinejoin="round" />
      <circle cx={x(points.length - 1)} cy={y(last.rating)} r="3.5" fill="#2F4FD8" />
      <text x={pad.l} y={H - 4} fontSize="11" fill="#6B7280">
        {formatShortDate(points[0].at)}
      </text>
      <text x={W - pad.r} y={H - 4} fontSize="11" fill="#6B7280" textAnchor="end">
        {formatShortDate(last.at)}
      </text>
    </svg>
  );
}
