import { useEffect, useState } from 'react';
import { fetchExport } from '../api/hooks';
import type { ExportText } from '../api/types';
import { Modal, Spinner } from './ui';
import { ProblemMessage } from './ProblemMessage';

/** Copy-ready WhatsApp/Telegram text, generated server-side. */
export function FixtureTextPanel({
  tournamentId,
  type,
  round,
  open,
  onClose,
}: {
  tournamentId: string;
  type: ExportText['type'];
  round?: number | null;
  open: boolean;
  onClose: () => void;
}) {
  const [data, setData] = useState<ExportText | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    setData(null);
    setError(null);
    setCopied(false);
    fetchExport(tournamentId, type, round)
      .then((d) => !cancelled && setData(d))
      .catch((e: unknown) => !cancelled && setError(e));
    return () => {
      cancelled = true;
    };
  }, [open, tournamentId, type, round]);

  const copy = async () => {
    if (!data) return;
    try {
      await navigator.clipboard.writeText(data.text);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };

  const title = type === 'fixtures' ? 'Fixture text' : type === 'results' ? 'Result text' : 'Standings text';
  return (
    <Modal open={open} onClose={onClose} title={title}>
      {error ? <ProblemMessage error={error} /> : !data ? <Spinner /> : (
        <>
          <textarea readOnly className="input h-64 font-mono text-xs" value={data.text} onFocus={(e) => e.currentTarget.select()} />
          <div className="mt-3 flex flex-wrap justify-end gap-2">
            <button className="btn" onClick={copy}>
              {copied ? 'Copied' : 'Copy text'}
            </button>
            <a className="btn-primary" href={`https://wa.me/?text=${encodeURIComponent(data.text)}`} target="_blank" rel="noopener noreferrer">
              Share to WhatsApp
            </a>
          </div>
        </>
      )}
    </Modal>
  );
}
