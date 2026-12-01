import { useEffect, useState } from 'react';
import axios from 'axios';
import { Eye, EyeOff } from 'lucide-react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { useQueryClient } from '@tanstack/react-query';
import { useAppDispatch, useAppSelector } from '../../store/hooks';
import { authenticated, type Auth } from '../../store/authSlice';
import { axiosClient, apiError } from '../../api/axiosClient';
import { useCart } from '../../hooks/useCart';
import { skipAdminMerge } from '../../features/cart/guestCart';
import ResendVerificationForm from './ResendVerificationForm';

type Values = {
  fullName: string;
  phone: string;
  email: string;
  password: string;
  confirmPassword: string;
};

interface RegistrationResponse {
  status: string;
  message: string;
}

function errorCode(error: unknown) {
  return axios.isAxiosError(error) ? error.response?.data?.code : undefined;
}

export default function AuthPage({
  registerMode = false,
}: {
  registerMode?: boolean;
}) {
  const {
    register,
    handleSubmit,
    getValues,
    getFieldState,
    setError,
    trigger,
    watch,
    formState: { errors, isSubmitting },
  } = useForm<Values>({ shouldFocusError: true });
  const [error, setRequestError] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [showResend, setShowResend] = useState(false);
  const [resendEmail, setResendEmail] = useState('');
  const dispatch = useAppDispatch();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const { refresh, prepareAuthentication, finishAuthentication, mergePending } =
    useCart();
  const authUser = useAppSelector((s) => s.auth.user);
  const client = useQueryClient();
  const requestedRedirect = params.get('redirect') ?? '';
  const redirect =
    /^\/account(\?tab=(profile|orders|password))?$/.test(requestedRedirect) ||
    requestedRedirect === '/checkout' ||
    /^\/checkout\/success\?order=[1-9]\d{0,18}$/.test(requestedRedirect) ||
    /^\/books\/[1-9]\d*(#book-reviews)?$/.test(requestedRedirect)
      ? requestedRedirect
      : '/';

  const password = watch('password');
  useEffect(() => {
    if (registerMode && getFieldState('confirmPassword').isTouched)
      void trigger('confirmPassword');
  }, [getFieldState, password, registerMode, trigger]);

  const submit = async (values: Values) => {
    setRequestError('');

    if (registerMode) {
      try {
        await axiosClient.post<RegistrationResponse>('/auth/register', {
          ...values,
          fullName: values.fullName.trim(),
          phone: values.phone.trim(),
          email: values.email.trim(),
        });
        navigate(`/verify-email?email=${encodeURIComponent(values.email.trim())}`, {
          replace: true,
          state: { resendCooldownSeconds: 60 },
        });
      } catch (e) {
        if (errorCode(e) === 'EMAIL_EXISTS') {
          const detail = axios.isAxiosError(e)
            ? e.response?.data?.detail
            : undefined;
          setError(
            'email',
            {
              type: 'server',
              message:
                detail ??
                'Email đã được sử dụng. Vui lòng đăng nhập hoặc sử dụng email khác.',
            },
            { shouldFocus: true },
          );
        } else {
          setRequestError(apiError(e));
        }
      }
      return;
    }

    try {
      prepareAuthentication();
      await client.cancelQueries({ queryKey: ['cart'] });
      const { data } = await axiosClient.post<Auth>('/auth/login', values);
      dispatch(authenticated(data));
      await finishAuthentication(data.user);
      navigate(data.user.role === 'ADMIN' ? '/admin' : redirect, {
        replace: true,
      });
    } catch (e) {
      setRequestError(
        errorCode(e) === 'EMAIL_NOT_VERIFIED'
          ? 'Email chưa được xác minh. Vui lòng nhập mã OTP hoặc yêu cầu gửi lại mã.'
          : apiError(e),
      );
      if (errorCode(e) === 'EMAIL_NOT_VERIFIED') {
        setResendEmail(getValues('email'));
        setShowResend(true);
      }
      try {
        skipAdminMerge();
      } catch {
        /* The cart status retains the storage error. */
      }
      void refresh();
    }
  };

  return (
    <main className="container inner-page">
      <section className="panel auth-panel">
        <span className="eyebrow">CHÀO BẠN ĐẾN ECOBOOK</span>
        <h1>{registerMode ? 'Tạo tài khoản đọc sách' : 'Đăng nhập EcoBook'}</h1>
        <p>Giỏ sách của bạn được giữ nguyên khi đăng nhập.</p>
        {!registerMode && authUser && (
          <button
            className="button"
            onClick={async () => {
              try {
                await finishAuthentication(authUser);
                navigate(authUser.role === 'ADMIN' ? '/admin' : redirect, {
                  replace: true,
                });
              } catch (e) {
                setRequestError(apiError(e));
              }
            }}
          >
            {mergePending ? 'Thử gộp giỏ lại' : 'Tiếp tục'}
          </button>
        )}
        <form
          onSubmit={handleSubmit(submit)}
          className={`
            form-grid tw-grid tw-grid-cols-[1fr_1fr] tw-gap-[17px]
            mobile:tw-grid-cols-[1fr]
          `}
          noValidate
        >
          {registerMode && (
            <>
              <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
                <label htmlFor="name">Họ và tên</label>
                <input
                  id="name"
                  autoComplete="name"
                  maxLength={150}
                  aria-invalid={Boolean(errors.fullName)}
                  aria-describedby={errors.fullName ? 'name-error' : undefined}
                  {...register('fullName', {
                    setValueAs: (value: string) => value.trim(),
                    required: 'Vui lòng nhập họ tên.',
                    validate: (value) =>
                      value.length > 0 || 'Vui lòng nhập họ tên.',
                    maxLength: {
                      value: 150,
                      message: 'Họ và tên không được vượt quá 150 ký tự.',
                    },
                  })}
                />
                <small id="name-error" className="field-error">
                  {errors.fullName?.message}
                </small>
              </div>
              <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
                <label htmlFor="auth-phone">Số điện thoại</label>
                <input
                  id="auth-phone"
                  type="tel"
                  autoComplete="tel"
                  maxLength={10}
                  aria-invalid={Boolean(errors.phone)}
                  aria-describedby={errors.phone ? 'phone-error' : undefined}
                  {...register('phone', {
                    setValueAs: (value: string) => value.trim(),
                    pattern: {
                      value: /^0[0-9]{9}$/,
                      message:
                        'Số điện thoại phải gồm 10 chữ số, bắt đầu bằng 0.',
                    },
                    required: 'Vui lòng nhập số điện thoại.',
                  })}
                />
                <small id="phone-error" className="field-error">
                  {errors.phone?.message}
                </small>
              </div>
            </>
          )}
          <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
            <label htmlFor="auth-email">Email</label>
            <input
              id="auth-email"
              type="email"
              autoComplete="email"
              maxLength={registerMode ? 255 : undefined}
              aria-invalid={Boolean(errors.email)}
              aria-describedby={errors.email ? 'email-error' : undefined}
              {...register('email', {
                setValueAs: registerMode
                  ? (value: string) => value.trim()
                  : undefined,
                required: 'Vui lòng nhập email.',
                ...(registerMode && {
                  maxLength: {
                    value: 255,
                    message: 'Email không được vượt quá 255 ký tự.',
                  },
                }),
                pattern: {
                  value: /^[^\s@]+@[^\s@]+\.[^\s@]+$/,
                  message: 'Email không hợp lệ.',
                },
              })}
            />
            <small id="email-error" className="field-error">
              {errors.email?.message}
            </small>
          </div>
          <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
            <label htmlFor="password">Mật khẩu</label>
            <div className="auth-password-input">
              <input
                id="password"
                type={showPassword ? 'text' : 'password'}
                autoComplete={registerMode ? 'new-password' : 'current-password'}
                maxLength={registerMode ? 72 : undefined}
                aria-invalid={Boolean(errors.password)}
                aria-describedby={
                  errors.password ? 'password-error' : undefined
                }
                {...register('password', {
                  required: 'Vui lòng nhập mật khẩu.',
                  ...(registerMode && {
                    minLength: {
                      value: 6,
                      message: 'Mật khẩu ít nhất 6 ký tự.',
                    },
                    validate: (value) =>
                      new TextEncoder().encode(value).length <= 72 ||
                      'Mật khẩu không được vượt quá 72 byte UTF-8.',
                  }),
                })}
              />
              <button
                type="button"
                className="auth-password-toggle"
                aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                aria-pressed={showPassword}
                onClick={() => setShowPassword((visible) => !visible)}
              >
                {showPassword ? (
                  <EyeOff size={18} aria-hidden="true" />
                ) : (
                  <Eye size={18} aria-hidden="true" />
                )}
              </button>
            </div>
            <small id="password-error" className="field-error">
              {errors.password?.message}
            </small>
          </div>
          {registerMode && (
            <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
              <label htmlFor="confirmPassword">Xác nhận mật khẩu</label>
              <div className="auth-password-input">
                <input
                  id="confirmPassword"
                  type={showConfirmPassword ? 'text' : 'password'}
                  autoComplete="new-password"
                  maxLength={72}
                  aria-invalid={Boolean(errors.confirmPassword)}
                  aria-describedby={
                    errors.confirmPassword ? 'confirm-error' : undefined
                  }
                  {...register('confirmPassword', {
                    required: 'Vui lòng xác nhận mật khẩu.',
                    minLength: {
                      value: 6,
                      message: 'Mật khẩu ít nhất 6 ký tự.',
                    },
                    validate: (value) =>
                      (new TextEncoder().encode(value).length <= 72 &&
                        value === getValues('password')) ||
                      (new TextEncoder().encode(value).length > 72
                        ? 'Mật khẩu không được vượt quá 72 byte UTF-8.'
                        : 'Xác nhận mật khẩu không khớp.'),
                  })}
                />
                <button
                  type="button"
                  className="auth-password-toggle"
                  aria-label={
                    showConfirmPassword
                      ? 'Ẩn mật khẩu xác nhận'
                      : 'Hiện mật khẩu xác nhận'
                  }
                  aria-pressed={showConfirmPassword}
                  onClick={() =>
                    setShowConfirmPassword((visible) => !visible)
                  }
                >
                  {showConfirmPassword ? (
                    <EyeOff size={18} aria-hidden="true" />
                  ) : (
                    <Eye size={18} aria-hidden="true" />
                  )}
                </button>
              </div>
              <small id="confirm-error" className="field-error">
                {errors.confirmPassword?.message}
              </small>
            </div>
          )}
          {error && (
            <p className="field-error wide" role="alert">
              {error}
            </p>
          )}
          <button className="button wide" disabled={isSubmitting}>
            {isSubmitting
              ? 'Đang xử lý…'
              : registerMode
                ? 'Tạo tài khoản'
                : 'Đăng nhập'}
          </button>
        </form>
        {showResend && (
          <ResendVerificationForm
            key={resendEmail}
            initialEmail={resendEmail}
          />
        )}
        <p>
          <Link
            className="back-link"
            to={`/${registerMode ? 'login' : 'register'}?redirect=${redirect}`}
          >
            {registerMode
              ? 'Đã có tài khoản? Đăng nhập'
              : 'Chưa có tài khoản? Đăng ký'}
          </Link>
        </p>
      </section>
    </main>
  );
}
