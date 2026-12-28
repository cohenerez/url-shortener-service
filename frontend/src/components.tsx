import QRCode from 'qrcode';
import { useEffect, useRef, useState, type FormEvent, type InputHTMLAttributes, type ReactNode } from 'react';
import { messageOf } from './api';

export function Field({ label, hint, ...input }: { label: string; hint?: string } & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <label className="field">
      <span>{label}</span>
      <input {...input} />
      {hint && <small>{hint}</small>}
    </label>
  );
}

export function ErrorMessage({ children }: { children: ReactNode }) {
  return children ? <p className="error" role="alert">{children}</p> : null;
}

/** Runs a form's action, blocks double submits, and keeps the error to show. */
export function useSubmit(action: () => Promise<void>) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  async function submit(event?: FormEvent) {
    event?.preventDefault();
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      await action();
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setBusy(false);
    }
  }
  return { submit, busy, error };
}

export function CopyButton({ text }: { text: string }) {
  const [label, setLabel] = useState('Copy');
  useEffect(() => {
    if (label === 'Copy') return;
    const timer = setTimeout(() => setLabel('Copy'), 2000);
    return () => clearTimeout(timer);
  }, [label]);
  return (
    <button
      type="button"
      aria-live="polite"
      onClick={() => {
        // The clipboard is available only over https and on localhost.
        Promise.resolve()
          .then(() => navigator.clipboard.writeText(text))
          .then(() => setLabel('Copied'), () => setLabel('Copy failed'));
      }}
    >
      {label}
    </button>
  );
}

export function QrCode({ url, code }: { url: string; code: string }) {
  const [image, setImage] = useState('');
  useEffect(() => {
    let current = true;
    QRCode.toDataURL(url, { width: 480, margin: 2 }).then((data) => current && setImage(data));
    return () => {
      current = false;
    };
  }, [url]);
  if (!image) return null;
  return (
    <div className="qr">
      <img src={image} alt={`QR code for ${url}`} width="200" height="200" />
      <a className="button" href={image} download={`qr-${code}.png`}>Download PNG</a>
    </div>
  );
}

export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);
  return (
    <dialog ref={ref} aria-label={title} onCancel={(event) => { event.preventDefault(); onClose(); }}>
      <h2>{title}</h2>
      {children}
    </dialog>
  );
}
