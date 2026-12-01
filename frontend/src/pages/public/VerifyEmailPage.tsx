import { useEffect, useState, type FormEvent } from 'react';
import axios from 'axios';
import { CircleCheck, CircleHelp, LoaderCircle, Mail } from 'lucide-react';
import {
  Link,
  useLocation,
  useNavigate,
  useSearchParams,
} from 'react-router-dom';
import { axiosClient, apiError } from '../../api/axiosClient';
import ResendVerificationForm from './ResendVerificationForm';

export default function VerifyEmailPage() {
  const [params] = useSearchParams();
  const location = useLocation();
  const navigate = useNavigate();
  const email = params.get('email')?.trim() ?? '';
  const [code, setCode] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isVerified, setIsVerified] = useState(false);
  const [error, setError] = useState('');
  const initialCooldownSeconds =
    (location.state as { resendCooldownSeconds?: number } | null)
      ?.resendCooldownSeconds ?? (email ? 60 : 0);

  useEffect(() => {
    if (window.location.hash) {
      window.history.replaceState(
        window.history.state,
        '',
        `${window.location.pathname}${window.location.search}`,
      );
    }
  }, []);

  useEffect(() => {
    if (!isVerified) return;
    const timer = window.setTimeout(
      () => navigate('/login', { replace: true }),
      1200,
    );
    return () => window.clearTimeout(timer);
  }, [isVerified, navigate]);

  const verify = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (isSubmitting || isVerified) return;
    if (!email) {
      setError('Không tìm thấy email cần xác minh. Hãy yêu cầu gửi mã OTP.');
      return;
    }
    if (!/^[0-9]{6}$/.test(code)) {
      setError('Mã OTP phải gồm đúng 6 chữ số.');
      return;
    }

    setIsSubmitting(true);
    setError('');
    try {
      await axiosClient.post('/auth/verify-email', { email, code });
      setIsVerified(true);
      setCode('');
    } catch (e) {
      if (
        axios.isAxiosError(e) &&
        e.response?.data?.code === 'EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED'
      ) {
        setError('Bạn đã nhập sai quá số lần cho phép. Hãy yêu cầu mã OTP mới.');
      } else if (
        axios.isAxiosError(e) &&
        (e.response?.data?.code === 'EMAIL_VERIFICATION_INVALID_OR_EXPIRED' ||
          e.response?.data?.code === 'VALIDATION_ERROR')
      ) {
        setError('Mã OTP không hợp lệ hoặc đã hết hạn. Hãy kiểm tra mã hoặc yêu cầu mã mới.');
      } else {
        setError(apiError(e));
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <main className="verification-page">
      <section className="panel verification-card">
        <div className="verification-illustration" aria-hidden="true">
          <svg viewBox="0 0 180 120" fill="none">
            <path
              d="M20 74c-9 0-15-6-15-14s7-15 17-15c2-17 17-29 34-29 8 0 15 3 21 8 8-11 21-18 36-18 21 0 39 15 42 35 12 1 21 9 21 20s-9 19-21 19H20Z"
              fill="#E8F6EC"
            />
            <path
              d="M34 39a7 7 0 0 1 7-7h98a7 7 0 0 1 7 7v52a7 7 0 0 1-7 7H41a7 7 0 0 1-7-7V39Z"
              fill="#35B978"
            />
            <path
              d="M66 20a7 7 0 0 1 7-7h42a7 7 0 0 1 7 7v48a7 7 0 0 1-7 7H73a7 7 0 0 1-7-7V20Z"
              fill="#fff"
              stroke="#D8E9DD"
              strokeWidth="2"
            />
            <path
              d="M90 29 104 35v11c0 10-6 17-14 21-8-4-14-11-14-21V35l14-6Z"
              fill="#24A96D"
            />
            <path
              d="m84 45 4 4 8-9"
              stroke="#fff"
              strokeLinecap="round"
              strokeLinejoin="round"
              strokeWidth="3"
            />
            <path
              d="m35 42 52 35a6 6 0 0 0 7 0l52-35v48a7 7 0 0 1-7 7H42a7 7 0 0 1-7-7V42Z"
              fill="#55C987"
            />
            <path
              d="m35 42 52 35a6 6 0 0 0 7 0l52-35"
              stroke="#2DAF73"
              strokeLinecap="round"
              strokeWidth="2"
            />
            <path
              d="m151 19 4-9m7 18 10-2m-11-8 7-7"
              stroke="#1BAA69"
              strokeLinecap="round"
              strokeWidth="3"
            />
          </svg>
        </div>
        {isVerified ? (
          <div className="verification-success">
            <CircleCheck size={42} aria-hidden="true" />
            <h1>Xác minh thành công</h1>
            <p role="status">Đang chuyển bạn đến trang đăng nhập…</p>
            <Link className="button verification-submit" to="/login">
              Đăng nhập ngay
            </Link>
          </div>
        ) : (
          <>
            <h1>Xác minh email</h1>
            <p className="verification-description">
              Chúng tôi đã gửi mã xác minh gồm 6 chữ số đến email của bạn:
            </p>
            <div className="verification-email">
              <Mail size={15} aria-hidden="true" />
              <span>{email || 'Chưa có email xác minh'}</span>
            </div>
            {!email && (
              <p role="alert" className="field-error verification-error">
                Không tìm thấy email cần xác minh. Hãy yêu cầu gửi mã OTP.
              </p>
            )}
            <form onSubmit={verify} className="verification-form" noValidate>
              <label htmlFor="verification-otp">Nhập mã OTP gồm 6 chữ số</label>
              <div className="verification-otp">
                <input
                  id="verification-otp"
                  className="verification-otp__input"
                  type="text"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  pattern="[0-9]{6}"
                  maxLength={6}
                  required
                  disabled={!email || isSubmitting}
                  value={code}
                  onFocus={(event) =>
                    event.currentTarget.setSelectionRange(code.length, code.length)
                  }
                  onClick={(event) =>
                    event.currentTarget.setSelectionRange(code.length, code.length)
                  }
                  onChange={(event) =>
                    setCode(event.target.value.replace(/[^0-9]/g, '').slice(0, 6))
                  }
                  aria-describedby={error ? 'verification-otp-error' : undefined}
                />
                <div className="verification-otp__slots" aria-hidden="true">
                  {Array.from({ length: 6 }, (_, index) => (
                    <span
                      key={index}
                      className={
                        index === code.length && !isSubmitting
                          ? 'verification-otp__slot is-current'
                          : 'verification-otp__slot'
                      }
                    >
                      {code[index] ?? ''}
                    </span>
                  ))}
                </div>
              </div>
              {error && (
                <p
                  id="verification-otp-error"
                  role="alert"
                  className="field-error verification-error"
                >
                  {error}
                </p>
              )}
              <button
                type="submit"
                className="button verification-submit"
                disabled={!email || isSubmitting}
              >
                {isSubmitting ? (
                  <>
                    <LoaderCircle
                      className="verification-spinner"
                      size={18}
                      aria-hidden="true"
                    />
                    Đang xác minh…
                  </>
                ) : (
                  <>
                    <CircleCheck size={17} aria-hidden="true" />
                    Xác minh tài khoản
                  </>
                )}
              </button>
            </form>
            <ResendVerificationForm
              initialEmail={email}
              initialCooldownSeconds={initialCooldownSeconds}
              lockEmail={Boolean(email)}
              compact={Boolean(email)}
            />
            {!email && (
              <p className="verification-help">
                <CircleHelp size={15} aria-hidden="true" />
                Kiểm tra email để bắt đầu xác minh tài khoản.
              </p>
            )}
            {email && (
              <p className="verification-help">
                <CircleHelp size={15} aria-hidden="true" />
                Kiểm tra hộp thư đến, thư rác hoặc mục Quảng cáo nhé!
              </p>
            )}
            <p className="verification-back">
              <Link className="back-link" to="/login">
                Quay lại đăng nhập
              </Link>
            </p>
          </>
        )}
      </section>
    </main>
  );
}
