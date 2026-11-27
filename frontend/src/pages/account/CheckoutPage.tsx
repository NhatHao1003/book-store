import {
  ArrowLeft,
  MapPin,
  Truck,
  Banknote,
  Info,
  BookOpen,
  CheckCircle2,
} from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { isAxiosError } from 'axios';
import { useState, useRef, useEffect } from 'react';
import { useAppSelector } from '../../store/hooks';
import { axiosClient, apiError } from '../../api/axiosClient';
import type { OrderReceipt } from '../../api/contracts';
import { useQueryClient } from '@tanstack/react-query';
import { useCart } from '../../hooks/useCart';
import CheckoutSteps from '../../components/common/CheckoutSteps';
import OrderSummary from '../../components/cart/OrderSummary';
import BookCover from '../../components/book/BookCover';
import { formatCurrency as money } from '../../utils/formatCurrency';

const schema = z.object({
  fullName: z
    .string()
    .trim()
    .min(2, 'Vui lòng nhập họ và tên người nhận (ít nhất 2 ký tự).'),
  phone: z
    .string()
    .trim()
    .regex(/^0\d{9}$/, 'Số điện thoại gồm 10 chữ số và bắt đầu bằng 0.'),
  email: z.string().trim().email('Vui lòng nhập email hợp lệ.'),
  address: z
    .string()
    .trim()
    .min(10, 'Vui lòng nhập địa chỉ đầy đủ (ít nhất 10 ký tự).'),
  note: z.string().max(500, 'Ghi chú tối đa 500 ký tự.'),
  paymentMethod: z.enum(['COD', 'SEPAY']),
  consent: z
    .boolean()
    .refine((value) => value, 'Vui lòng xác nhận thông tin nhận hàng.'),
});

type CheckoutForm = z.infer<typeof schema>;
const attemptSchema = z.object({
  key: z.uuid(),
  form: schema,
  promotionCode: z.string().max(50).nullable().optional(),
});
type CheckoutAttempt = z.infer<typeof attemptSchema>;

export default function CheckoutPage() {
  const { items, count, cart, refresh, loading, error, mergePending, busy } =
    useCart();
  const navigate = useNavigate();
  const user = useAppSelector((s) => s.auth.user);
  const token = useAppSelector((s) => s.auth.token);
  const [submitError, setSubmitError] = useState('');
  const [pending, setPending] = useState<CheckoutAttempt | null>(null);
  const [recovering, setRecovering] = useState(false);
  const [storageError, setStorageError] = useState(false);
  const owner = `${user?.id}:${token}`;
  const currentOwner = useRef(owner);
  currentOwner.current = owner;
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);
  const client = useQueryClient();
  const cartUpdating = busy && !loading && !error && !mergePending;
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<CheckoutForm>({
    resolver: zodResolver(schema),
    defaultValues: { note: '', consent: false, paymentMethod: 'COD' },
  });
  useEffect(() => {
    if (user)
      reset({
        fullName: user.fullName,
        phone: user.phone,
        email: user.email,
        address: user.address ?? '',
        note: '',
        consent: false,
        paymentMethod: 'COD',
      });
    setPending(null);
    setRecovering(false);
    setStorageError(false);
    setSubmitError('');
    if (user) {
      try {
        const saved = sessionStorage.getItem(`ecobook-checkout:${user.id}`);
        if (saved) setPending(attemptSchema.parse(JSON.parse(saved)));
      } catch {
        setStorageError(true);
        setSubmitError('Không đọc được yêu cầu đặt hàng đã lưu. Kiểm tra lịch sử đơn hàng trước khi đặt lại.');
      }
    }
  }, [user, reset]);
  const submitAttempt = async (attempt: CheckoutAttempt, recoverOnly = true) => {
    if (!user || !token || user.role !== 'CUSTOMER' || recovering || mergePending || cartUpdating) return;
    const accountId = user.id;
    const data = attempt.form;
    setSubmitError('');
    setRecovering(true);
    try {
      const { data: receipt } = await axiosClient.post<OrderReceipt>(
        recoverOnly ? '/orders?recoverOnly=true' : '/orders',
        {
          receiverName: data.fullName,
          receiverPhone: data.phone,
          email: data.email,
          shippingAddress: data.address,
          note: data.note,
          paymentMethod: data.paymentMethod,
          promotionCode: attempt.promotionCode,
        },
        { headers: { 'Idempotency-Key': attempt.key, Authorization: `Bearer ${token}` } },
      );
      if (!mounted.current || currentOwner.current !== owner) return;
      if (!Number.isSafeInteger(receipt.id) || receipt.id <= 0)
        throw new Error('Phản hồi đặt hàng chưa xác định. Vui lòng thử lại cùng yêu cầu.');
      try { sessionStorage.removeItem(`ecobook-checkout:${accountId}`); } catch { /* A retry returns this same order. */ }
      setPending(null);
      navigate('/checkout/success?order=' + receipt.id, { state: receipt, replace: true });
      void refresh().catch(() => {});
      void client.invalidateQueries({ queryKey: ['books'] });
      void client.invalidateQueries({ queryKey: ['recommendations'] });
    } catch (e) {
      if (mounted.current && currentOwner.current === owner) {
        const voucherRejected = isAxiosError(e) && ['INVALID_PROMOTION', 'PROMOTION_MINIMUM'].includes(e.response?.data?.code);
        if (isAxiosError(e) && (e.response?.data?.code === 'CHECKOUT_RECONFIRM_REQUIRED' || voucherRejected)) {
          try {
            await refresh({ throwOnError: true });
            if (!mounted.current || currentOwner.current !== owner) return;
            void client.invalidateQueries({ queryKey: ['available-vouchers', `account:${accountId}`] });
            reset({ ...attempt.form, consent: false });
          } catch {
            setSubmitError('Chưa tải được giỏ hiện tại. Vui lòng thử lại yêu cầu trước.');
            return;
          }
        }
        if (isAxiosError(e) && ([400, 403, 422].includes(e.response?.status ?? 0)
          || ['SEPAY_DISABLED', 'INSUFFICIENT_STOCK', 'BOOK_UNAVAILABLE', 'INVALID_PAYMENT_AMOUNT', 'CHECKOUT_RECONFIRM_REQUIRED']
            .includes(e.response?.data?.code))) {
          try {
            sessionStorage.removeItem(`ecobook-checkout:${accountId}`);
            setPending(null);
          } catch { /* Retain the request if storage is unavailable. */ }
        }
        setSubmitError(apiError(e));
      }
    } finally {
      if (mounted.current && currentOwner.current === owner) setRecovering(false);
    }
  };
  const onSubmit = async (data: CheckoutForm) => {
    if (busy || mergePending || !items.length || !user || user.role !== 'CUSTOMER' || pending || storageError) return;
    const attempt = { key: crypto.randomUUID(), form: data, promotionCode: cart?.promotionCode };
    try {
      sessionStorage.setItem(`ecobook-checkout:${user.id}`, JSON.stringify(attempt));
    } catch {
      setSubmitError('Không lưu được yêu cầu đặt hàng. Vui lòng cho phép sessionStorage rồi thử lại.');
      return;
    }
    setPending(attempt);
    await submitAttempt(attempt, false);
  };
  if ((loading || error || mergePending) && !pending && !storageError) return null;
  if (!token || !user)
    return (
      <main className="container inner-page empty-state panel">
        <h1>Đăng nhập để đặt sách</h1>
        <p>Giỏ hàng của bạn sẽ được giữ nguyên.</p>
        <Link
          className="button"
          to="/login?redirect=/checkout"
        >
          Đăng nhập / Đăng ký
        </Link>
      </main>
    );
  if (user.role !== 'CUSTOMER')
    return (
      <main className="container inner-page empty-state panel">
        <h1>Tài khoản Admin không đặt hàng</h1>
        <Link
          className="button"
          to="/"
        >
          Về trang chủ
        </Link>
      </main>
    );
  if (pending || storageError)
    return (
      <main className="container inner-page panel">
        <h1>Kiểm tra yêu cầu đặt hàng</h1>
        <p>Tiếp tục yêu cầu trước để tránh tạo đơn trùng khi mất kết nối.</p>
        {submitError && <p role="alert">{submitError}</p>}
        {mergePending && <p role="status">Đang gộp giỏ hàng, vui lòng chờ trước khi thử lại.</p>}
        {pending && <button className="button" disabled={recovering || mergePending || cartUpdating} onClick={() => void submitAttempt(pending)}>
          {recovering ? 'Đang kiểm tra…' : 'Thử lại yêu cầu đặt hàng'}
        </button>}
        <Link to="/account?tab=orders">Xem lịch sử đơn hàng</Link>
      </main>
    );
  if (!items.length)
    return (
      <main className="container inner-page">
        <CheckoutSteps step={2} />
        <section className="empty-state panel">
          <BookOpen size={45} />
          <h1>Bạn chưa chọn cuốn sách nào</h1>
          <p>Hãy thêm sách vào giỏ trước khi thanh toán nhé.</p>
          <Link
            to="/"
            className="button"
          >
            Khám phá sách
          </Link>
        </section>
      </main>
    );
  return (
    <main className="container inner-page">
      <div className="breadcrumb">
        <Link to="/">Trang chủ</Link>
        <span>/</span>
        <Link to="/cart">Giỏ hàng</Link>
        <span>/</span>
        <span>Thanh toán</span>
      </div>
      <CheckoutSteps step={2} />
      <div className="page-title">
        <span className="eyebrow">CHỈ CÒN MỘT BƯỚC NỮA</span>
        <h1>Mang tri thức về nhà</h1>
        <p>Điền thông tin nhận hàng để hoàn tất hành trình chọn sách.</p>
      </div>
      <div className="demo-notice">
        <Info size={18} />
        <span>
          <strong>Đặt hàng.</strong> Thông tin của bạn được gửi đến cửa hàng
          để tạo đơn và giao sách.
        </span>
      </div>
      {submitError && (
        <p
          role="alert"
          className="field-error"
        >
          {submitError}
        </p>
      )}
      <div
        className={`
          purchase-layout tw-grid tw-grid-cols-[minmax(0,_1fr)_345px]
          tw-gap-[25px] tw-items-start
          compact:tw-grid-cols-[minmax(0,_1fr)_310px] compact:tw-gap-[18px]
          tablet:tw-grid-cols-[1fr]
        `}
      >
        <div>
          <form
            id="checkout-form"
            onSubmit={handleSubmit(onSubmit)}
            noValidate
          >
            <section className="form-section panel">
              <h2>
                <span className="section-number">01</span>
                <MapPin size={20} /> Thông tin nhận hàng
              </h2>
              <div
                className={`
                  form-grid tw-grid tw-grid-cols-[1fr_1fr] tw-gap-[17px]
                  mobile:tw-grid-cols-[1fr]
                `}
              >
                <div className="form-field tw-flex tw-flex-col tw-gap-2">
                  <label htmlFor="fullName">
                    Họ và tên <b>*</b>
                  </label>
                  <input
                    id="fullName"
                    autoComplete="name"
                    placeholder="Nguyễn Minh Anh"
                    {...register('fullName')}
                    aria-invalid={!!errors.fullName}
                    aria-describedby="fullName-error"
                  />
                  <small
                    id="fullName-error"
                    className="field-error"
                  >
                    {errors.fullName?.message}
                  </small>
                </div>
                <div className="form-field tw-flex tw-flex-col tw-gap-2">
                  <label htmlFor="phone">
                    Số điện thoại <b>*</b>
                  </label>
                  <input
                    id="phone"
                    type="tel"
                    autoComplete="tel"
                    placeholder="09xxxxxxxx"
                    {...register('phone')}
                    aria-invalid={!!errors.phone}
                    aria-describedby="phone-error"
                  />
                  <small
                    id="phone-error"
                    className="field-error"
                  >
                    {errors.phone?.message}
                  </small>
                </div>
                <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
                  <label htmlFor="email">
                    Email <b>*</b>
                  </label>
                  <input
                    id="email"
                    type="email"
                    autoComplete="email"
                    placeholder="ban@email.com"
                    {...register('email')}
                    aria-invalid={!!errors.email}
                    aria-describedby="email-error"
                  />
                  <small
                    id="email-error"
                    className="field-error"
                  >
                    {errors.email?.message}
                  </small>
                </div>
                <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
                  <label htmlFor="address">
                    Địa chỉ nhận hàng <b>*</b>
                  </label>
                  <textarea
                    id="address"
                    autoComplete="street-address"
                    rows={3}
                    placeholder="Số nhà, tên đường, phường/xã, tỉnh/thành phố"
                    {...register('address')}
                    aria-invalid={!!errors.address}
                    aria-describedby="address-error"
                  />
                  <small
                    id="address-error"
                    className="field-error"
                  >
                    {errors.address?.message}
                  </small>
                </div>
                <div className="form-field tw-flex tw-flex-col tw-gap-2 wide">
                  <label htmlFor="note">
                    Ghi chú <span className="muted">(không bắt buộc)</span>
                  </label>
                  <textarea
                    id="note"
                    rows={2}
                    placeholder="Lời nhắn cho đơn hàng của bạn…"
                    {...register('note')}
                  />
                  <small className="field-error">{errors.note?.message}</small>
                </div>
              </div>
            </section>
            <section className="form-section panel">
              <h2>
                <span className="section-number">02</span>
                <Truck size={20} /> Phương thức giao hàng
              </h2>
              <div className="method-option">
                <span className="radio-dot" />
                <div>
                  <strong>Giao hàng tiêu chuẩn</strong>
                  <p>Giao đến địa chỉ nhận hàng của bạn</p>
                </div>
                <b>
                  {cart?.shippingFee === 0
                    ? 'Miễn phí'
                    : money(cart?.shippingFee ?? 0)}
                </b>
              </div>
            </section>
            <section className="form-section panel">
              <h2>
                <span className="section-number">03</span>
                <Banknote size={20} /> Phương thức thanh toán
              </h2>
              <label className="method-option">
                <input
                  type="radio"
                  value="COD"
                  {...register('paymentMethod')}
                />
                <Banknote size={25} />
                <div>
                  <strong>Thanh toán khi nhận hàng (COD)</strong>
                  <p>Kiểm tra thông tin và thanh toán cho người giao hàng.</p>
                </div>
                <CheckCircle2 size={20} />
              </label>
              <label className="method-option">
                <input type="radio" value="SEPAY" {...register('paymentMethod')} />
                <Banknote size={25} />
                <div>
                  <strong>Chuyển khoản SePay</strong>
                  <p>Quét mã QR và chuyển đúng số tiền, nội dung của đơn hàng.</p>
                </div>
              </label>
              <label className="consent">
                <input
                  type="checkbox"
                  {...register('consent')}
                />
                <span>
                  Tôi đã kiểm tra và xác nhận thông tin nhận hàng chính xác.
                </span>
              </label>
              {errors.consent && (
                <p
                  className="field-error"
                  role="alert"
                >
                  {errors.consent.message}
                </p>
              )}
            </section>
          </form>
          <section className="checkout-books panel">
            <h2>
              Sách trong đơn hàng <small>({count} cuốn)</small>
              <Link to="/cart">Chỉnh sửa</Link>
            </h2>
            {items.map((i) => (
              <div
                className="mini-item"
                key={i.book.id}
              >
                <BookCover
                  book={i.book}
                  small
                />
                <div>
                  <strong>{i.book.title}</strong>
                  <p>{i.book.author}</p>
                  <small>Số lượng: {i.quantity}</small>
                </div>
                <b>{money(i.book.price * i.quantity)}</b>
              </div>
            ))}
          </section>
          <Link
            className="back-link"
            to="/cart"
          >
            <ArrowLeft size={16} /> Quay lại giỏ hàng
          </Link>
        </div>
        <OrderSummary
          checkout
          submitting={isSubmitting}
        />
      </div>
    </main>
  );
}
