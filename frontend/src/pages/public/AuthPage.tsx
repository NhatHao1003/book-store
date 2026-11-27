import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { useQueryClient } from '@tanstack/react-query';
import { useAppDispatch, useAppSelector } from '../../store/hooks';
import { authenticated, type Auth } from '../../store/authSlice';
import { axiosClient, apiError } from '../../api/axiosClient';
import { useCart } from '../../hooks/useCart';
import { skipAdminMerge } from '../../features/cart/guestCart';

type Values = {
  fullName: string;
  phone: string;
  email: string;
  password: string;
  confirmPassword: string;
};

export default function AuthPage({
  registerMode = false,
}: {
  registerMode?: boolean;
}) {
  const {
    register,
    handleSubmit,
    getValues,
    formState: { errors, isSubmitting },
  } = useForm<Values>();
  const [error, setError] = useState('');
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
  const submit = async (values: Values) => {
    setError('');
    try {
      prepareAuthentication();
      await client.cancelQueries({ queryKey: ['cart'] });
      const { data } = await axiosClient.post<Auth>(
        `/auth/${registerMode ? 'register' : 'login'}`,
        values,
      );
      dispatch(authenticated(data));
      await finishAuthentication(data.user);
      navigate(data.user.role === 'ADMIN' ? '/admin' : redirect, {
        replace: true,
      });
    } catch (e) {
      setError(apiError(e));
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
        {authUser && (
          <button
            className="button"
            onClick={async () => {
              try {
                await finishAuthentication(authUser);
                navigate(authUser.role === 'ADMIN' ? '/admin' : redirect, {
                  replace: true,
                });
              } catch (e) {
                setError(apiError(e));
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
                  {...register('fullName', {
                    required: 'Vui lòng nhập họ tên.',
                  })}
                />
                <small className="field-error">
                  {errors.fullName?.message}
                </small>
              </div>
              <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
                <label htmlFor="auth-phone">Số điện thoại</label>
                <input
                  id="auth-phone"
                  type="tel"
                  autoComplete="tel"
                  {...register('phone', {
                    pattern: {
                      value: /^0\d{9}$/,
                      message:
                        'Số điện thoại phải gồm 10 chữ số, bắt đầu bằng 0.',
                    },
                    required: 'Vui lòng nhập số điện thoại.',
                  })}
                />
                <small className="field-error">{errors.phone?.message}</small>
              </div>
            </>
          )}
          <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
            <label htmlFor="auth-email">Email</label>
            <input
              id="auth-email"
              type="email"
              autoComplete="email"
              {...register('email', {
                required: 'Vui lòng nhập email.',
                pattern: {
                  value: /^[^\s@]+@[^\s@]+\.[^\s@]+$/,
                  message: 'Email không hợp lệ.',
                },
              })}
            />
            <small className="field-error">{errors.email?.message}</small>
          </div>
          <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
            <label htmlFor="password">Mật khẩu</label>
            <input
              id="password"
              type="password"
              autoComplete={registerMode ? 'new-password' : 'current-password'}
              {...register('password', {
                required: 'Vui lòng nhập mật khẩu.',
                minLength: { value: 6, message: 'Mật khẩu ít nhất 6 ký tự.' },
              })}
            />
            <small className="field-error">{errors.password?.message}</small>
          </div>
          {registerMode && (
            <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
              <label htmlFor="confirmPassword">Xác nhận mật khẩu</label>
              <input
                id="confirmPassword"
                type="password"
                autoComplete="new-password"
                {...register('confirmPassword', {
                  validate: (value) =>
                    value === getValues('password') ||
                    'Xác nhận mật khẩu không khớp.',
                })}
              />
              <small className="field-error">
                {errors.confirmPassword?.message}
              </small>
            </div>
          )}
          {error && (
            <p
              className="field-error wide"
              role="alert"
            >
              {error}
            </p>
          )}
          <button
            className="button wide"
            disabled={isSubmitting}
          >
            {isSubmitting
              ? 'Đang xử lý…'
              : registerMode
                ? 'Tạo tài khoản'
                : 'Đăng nhập'}
          </button>
        </form>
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
