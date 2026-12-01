import { useEffect, useState, type FormEvent } from 'react';
import { Clock3, RefreshCw } from 'lucide-react';
import { axiosClient, apiError } from '../../api/axiosClient';

export default function ResendVerificationForm({
  initialEmail = '',
  initialCooldownSeconds = 0,
  lockEmail = false,
  compact = false,
}: {
  initialEmail?: string;
  initialCooldownSeconds?: number;
  lockEmail?: boolean;
  compact?: boolean;
}) {
  const [email, setEmail] = useState(initialEmail);
  const [secondsRemaining, setSecondsRemaining] = useState(
    Math.max(0, initialCooldownSeconds),
  );
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const formattedCooldown = `${String(Math.floor(secondsRemaining / 60)).padStart(
    2,
    '0',
  )}:${String(secondsRemaining % 60).padStart(2, '0')}`;

  useEffect(() => {
    if (secondsRemaining <= 0) return;
    const timer = window.setTimeout(
      () => setSecondsRemaining((seconds) => seconds - 1),
      1000,
    );
    return () => window.clearTimeout(timer);
  }, [secondsRemaining]);

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (isSubmitting || secondsRemaining > 0) return;
    setIsSubmitting(true);
    setMessage('');
    setError('');
    try {
      const { data } = await axiosClient.post<{ message?: string }>(
        '/auth/resend-verification',
        { email: email.trim() },
      );
      setMessage(
        data.message ??
          'Nếu email có thể nhận xác minh, yêu cầu đã được tiếp nhận.',
      );
      setSecondsRemaining(60);
    } catch (e) {
      setError(apiError(e));
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <section
      className={
        compact
          ? 'verification-resend'
          : 'form-field tw-flex tw-flex-col tw-gap-2 wide'
      }
    >
      {!compact && (
        <>
          <h2>Chưa nhận được mã OTP?</h2>
          <p>Yêu cầu gửi mã OTP mới đến email đang chờ xác minh.</p>
        </>
      )}
      <form onSubmit={submit} className="tw-flex tw-flex-col tw-gap-2">
        {!compact && (
          <>
            <label htmlFor="resend-verification-email">Email nhận mã OTP</label>
            <input
              id="resend-verification-email"
              type="email"
              autoComplete="email"
              maxLength={255}
              required
              readOnly={lockEmail}
              value={email}
              onChange={(event) => setEmail(event.target.value)}
            />
          </>
        )}
        {compact ? (
          <div className="verification-resend__line">
            <span>Bạn chưa nhận được mã?</span>
            <button
              type="submit"
              className="verification-resend__button"
              disabled={isSubmitting || secondsRemaining > 0}
            >
              {isSubmitting ? 'Đang gửi…' : 'Gửi lại mã OTP'}
              <RefreshCw size={15} aria-hidden="true" />
            </button>
          </div>
        ) : (
          <button
            type="submit"
            className="button"
            disabled={isSubmitting || secondsRemaining > 0}
          >
            {isSubmitting
              ? 'Đang gửi yêu cầu…'
              : secondsRemaining > 0
                ? `Thử lại sau ${secondsRemaining} giây`
                : 'Gửi lại mã OTP'}
          </button>
        )}
      </form>
      {compact && secondsRemaining > 0 && (
        <p className="verification-resend__countdown" aria-live="polite">
          <Clock3 size={14} aria-hidden="true" />
          Có thể gửi lại sau {formattedCooldown}
        </p>
      )}
      {message && (
        <p role="status" className="field-success verification-resend__message">
          {message}
        </p>
      )}
      {error && (
        <p role="alert" className="field-error verification-resend__message">
          {error}
        </p>
      )}
    </section>
  );
}
