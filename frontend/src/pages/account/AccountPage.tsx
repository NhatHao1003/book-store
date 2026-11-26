import { useState } from 'react';
import { Link, Navigate } from 'react-router-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Modal, message } from 'antd';
import {
  User,
  ShoppingBag,
  Clock,
  CheckCircle2,
  Truck,
  PackageCheck,
  XCircle,
  AlertCircle,
  ChevronRight,
  Lock,
  MapPin,
  Phone,
  Mail,
} from 'lucide-react';
import { useAppSelector, useAppDispatch } from '../../store/hooks';
import { userLoaded, authenticated, type Account } from '../../store/authSlice';
import { axiosClient, apiError } from '../../api/axiosClient';
import type { OrderReceipt } from '../../api/contracts';
import { formatCurrency as money } from '../../utils/formatCurrency';

const statusMap: Record<
  string,
  { label: string; bg: string; color: string; border: string }
> = {
  PENDING: {
    label: 'Chờ xác nhận',
    bg: '#fff7ed',
    color: '#c2410c',
    border: '#fdba74',
  },
  CONFIRMED: {
    label: 'Đã xác nhận',
    bg: '#eff6ff',
    color: '#1d4ed8',
    border: '#93c5fd',
  },
  SHIPPING: {
    label: 'Đang giao hàng',
    bg: '#f5f3ff',
    color: '#6d28d9',
    border: '#c4b5fd',
  },
  DELIVERED: {
    label: 'Giao thành công',
    bg: '#f0fdf4',
    color: '#15803d',
    border: '#86efac',
  },
  CANCELLED: {
    label: 'Đã hủy',
    bg: '#fef2f2',
    color: '#b91c1c',
    border: '#fca5a5',
  },
};

function StatusPill({ status }: { status: string }) {
  const conf = statusMap[status] ?? {
    label: status,
    bg: '#f3f4f6',
    color: '#4b5563',
    border: '#d1d5db',
  };
  return (
    <span
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        padding: '3px 10px',
        borderRadius: '9999px',
        fontSize: '12px',
        fontWeight: 600,
        backgroundColor: conf.bg,
        color: conf.color,
        border: `1px solid ${conf.border}`,
      }}
    >
      {conf.label}
    </span>
  );
}

const formatDate = (val: string) => {
  try {
    return new Date(val).toLocaleString('vi-VN', {
      dateStyle: 'medium',
      timeStyle: 'short',
    });
  } catch {
    return val;
  }
};

export default function AccountPage() {
  const user = useAppSelector((s) => s.auth.user);
  const token = useAppSelector((s) => s.auth.token);
  const dispatch = useAppDispatch();
  const client = useQueryClient();

  const [activeTab, setActiveTab] = useState<'profile' | 'orders'>('profile');
  const [orderFilter, setOrderFilter] = useState<string>('ALL');
  const [selectedOrder, setSelectedOrder] = useState<OrderReceipt | null>(null);
  const [cancelModalOrder, setCancelModalOrder] = useState<OrderReceipt | null>(
    null,
  );
  const [cancelReason, setCancelReason] = useState('');

  // Profile Form state
  const [profileForm, setProfileForm] = useState({
    fullName: user?.fullName ?? '',
    phone: user?.phone ?? '',
    address: user?.address ?? '',
  });
  const [profileSaving, setProfileSaving] = useState(false);

  // Password Form state
  const [pwdForm, setPwdForm] = useState({
    currentPassword: '',
    newPassword: '',
    confirmPassword: '',
  });
  const [pwdSaving, setPwdSaving] = useState(false);

  // Fetch orders
  const {
    data: orders = [],
    isLoading: loadingOrders,
    error: ordersError,
    refetch: refetchOrders,
  } = useQuery({
    queryKey: ['my-orders', token],
    enabled: !!token,
    queryFn: async () => {
      const res = await axiosClient.get<OrderReceipt[]>('/orders');
      return res.data;
    },
  });

  // Cancel order mutation
  const cancelMutation = useMutation({
    mutationFn: async ({
      id,
      reason,
    }: {
      id: number;
      reason: string;
    }) => {
      const res = await axiosClient.post<OrderReceipt>(`/orders/${id}/cancel`, {
        reason: reason.trim() || undefined,
      });
      return res.data;
    },
    onSuccess: (updated) => {
      message.success(`Đã hủy đơn hàng #${updated.code}`);
      setCancelModalOrder(null);
      setCancelReason('');
      if (selectedOrder?.id === updated.id) {
        setSelectedOrder(updated);
      }
      void client.invalidateQueries({ queryKey: ['my-orders'] });
      void client.invalidateQueries({ queryKey: ['books'] });
    },
    onError: (err) => {
      message.error(apiError(err));
    },
  });

  if (!token) {
    return <Navigate to="/login?redirect=/account" replace />;
  }

  const handleUpdateProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profileForm.fullName.trim()) {
      message.warning('Vui lòng nhập họ và tên.');
      return;
    }
    if (!profileForm.phone.trim().match(/^0\d{9}$/)) {
      message.warning('Số điện thoại phải gồm 10 chữ số bắt đầu bằng 0.');
      return;
    }
    setProfileSaving(true);
    try {
      const res = await axiosClient.put<Account>('/auth/profile', {
        fullName: profileForm.fullName.trim(),
        phone: profileForm.phone.trim(),
        address: profileForm.address.trim() || null,
      });
      dispatch(userLoaded(res.data));
      message.success('Cập nhật thông tin cá nhân thành công!');
    } catch (err) {
      message.error(apiError(err));
    } finally {
      setProfileSaving(false);
    }
  };

  const handleChangePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!pwdForm.currentPassword) {
      message.warning('Vui lòng nhập mật khẩu hiện tại.');
      return;
    }
    if (pwdForm.newPassword.length < 6) {
      message.warning('Mật khẩu mới phải từ 6 ký tự trở lên.');
      return;
    }
    if (pwdForm.newPassword !== pwdForm.confirmPassword) {
      message.warning('Xác nhận mật khẩu mới không khớp.');
      return;
    }
    setPwdSaving(true);
    try {
      const res = await axiosClient.put<{ token: string; user: Account }>(
        '/auth/password',
        pwdForm,
      );
      dispatch(authenticated(res.data));
      localStorage.setItem('ecobook-token', res.data.token);
      setPwdForm({
        currentPassword: '',
        newPassword: '',
        confirmPassword: '',
      });
      message.success('Đổi mật khẩu thành công!');
    } catch (err) {
      message.error(apiError(err));
    } finally {
      setPwdSaving(false);
    }
  };

  const filteredOrders =
    orderFilter === 'ALL'
      ? orders
      : orders.filter((o) => o.status === orderFilter);

  return (
    <main className="container inner-page">
      <div className="tw-mb-6 tw-flex tw-flex-wrap tw-items-center tw-justify-between tw-gap-4">
        <div>
          <span className="eyebrow">KHÁCH HÀNG THÂN THIẾT</span>
          <h1 className="tw-text-2xl tw-font-bold tw-text-gray-900">
            Quản lý tài khoản
          </h1>
          <p className="tw-text-sm tw-text-gray-600">
            Xin chào <strong>{user?.fullName}</strong> ({user?.email})
          </p>
        </div>

        {/* Tab switch buttons */}
        <div className="tw-flex tw-rounded-lg tw-bg-gray-100 tw-p-1">
          <button
            type="button"
            className={`tw-flex tw-items-center tw-gap-2 tw-rounded-md tw-px-4 tw-py-2 tw-text-sm tw-font-medium tw-transition-colors ${
              activeTab === 'profile'
                ? 'tw-bg-white tw-text-gray-900 tw-shadow-sm'
                : 'tw-text-gray-600 hover:tw-text-gray-900'
            }`}
            onClick={() => setActiveTab('profile')}
          >
            <User size={16} /> Thông tin cá nhân
          </button>
          <button
            type="button"
            className={`tw-flex tw-items-center tw-gap-2 tw-rounded-md tw-px-4 tw-py-2 tw-text-sm tw-font-medium tw-transition-colors ${
              activeTab === 'orders'
                ? 'tw-bg-white tw-text-gray-900 tw-shadow-sm'
                : 'tw-text-gray-600 hover:tw-text-gray-900'
            }`}
            onClick={() => setActiveTab('orders')}
          >
            <ShoppingBag size={16} /> Lịch sử đơn hàng ({orders.length})
          </button>
        </div>
      </div>

      {activeTab === 'profile' ? (
        <div className="tw-grid tw-grid-cols-1 tw-gap-6 md:tw-grid-cols-2">
          {/* Thông tin cá nhân */}
          <section className="panel">
            <div className="tw-mb-4 tw-flex tw-items-center tw-gap-2 tw-border-b tw-pb-3">
              <User size={20} className="tw-text-emerald-700" />
              <h2 className="tw-text-lg tw-font-semibold tw-text-gray-900">
                Thông tin cá nhân
              </h2>
            </div>
            <form onSubmit={handleUpdateProfile} className="tw-space-y-4">
              <div>
                <label className="tw-mb-1 tw-block tw-text-sm tw-font-medium tw-text-gray-700">
                  Họ và tên <span className="tw-text-red-500">*</span>
                </label>
                <input
                  type="text"
                  required
                  maxLength={150}
                  className="tw-w-full tw-rounded-md tw-border tw-border-gray-300 tw-p-2 tw-text-sm focus:tw-border-emerald-600 focus:tw-outline-none"
                  value={profileForm.fullName}
                  onChange={(e) =>
                    setProfileForm({ ...profileForm, fullName: e.target.value })
                  }
                  placeholder="Nhập họ và tên"
                />
              </div>

              <div>
                <label className="tw-mb-1 tw-block tw-text-sm tw-font-medium tw-text-gray-700">
                  Email
                </label>
                <input
                  type="email"
                  disabled
                  className="tw-w-full tw-rounded-md tw-border tw-border-gray-200 tw-bg-gray-50 tw-p-2 tw-text-sm tw-text-gray-500"
                  value={user?.email ?? ''}
                  title="Email đăng nhập không thể thay đổi"
                />
                <small className="tw-text-xs tw-text-gray-400">
                  Email dùng để đăng nhập và nhận thông báo đơn hàng.
                </small>
              </div>

              <div>
                <label className="tw-mb-1 tw-block tw-text-sm tw-font-medium tw-text-gray-700">
                  Số điện thoại <span className="tw-text-red-500">*</span>
                </label>
                <input
                  type="tel"
                  required
                  pattern="0[0-9]{9}"
                  maxLength={10}
                  className="tw-w-full tw-rounded-md tw-border tw-border-gray-300 tw-p-2 tw-text-sm focus:tw-border-emerald-600 focus:tw-outline-none"
                  value={profileForm.phone}
                  onChange={(e) =>
                    setProfileForm({ ...profileForm, phone: e.target.value })
                  }
                  placeholder="Ví dụ: 0912345678"
                />
                <small className="tw-text-xs tw-text-gray-400">
                  10 chữ số bắt đầu bằng 0.
                </small>
              </div>

              <div>
                <label className="tw-mb-1 tw-block tw-text-sm tw-font-medium tw-text-gray-700">
                  Địa chỉ giao hàng mặc định
                </label>
                <textarea
                  rows={3}
                  maxLength={1000}
                  className="tw-w-full tw-rounded-md tw-border tw-border-gray-300 tw-p-2 tw-text-sm focus:tw-border-emerald-600 focus:tw-outline-none"
                  value={profileForm.address}
                  onChange={(e) =>
                    setProfileForm({ ...profileForm, address: e.target.value })
                  }
                  placeholder="Số nhà, đường, phường/xã, quận/huyện, tỉnh/thành phố"
                />
              </div>

              <button
                type="submit"
                disabled={profileSaving}
                className="button tw-w-full"
              >
                {profileSaving ? 'Đang lưu…' : 'Lưu thông tin cá nhân'}
              </button>
            </form>
          </section>

          {/* Đổi mật khẩu */}
          <section className="panel">
            <div className="tw-mb-4 tw-flex tw-items-center tw-gap-2 tw-border-b tw-pb-3">
              <Lock size={20} className="tw-text-emerald-700" />
              <h2 className="tw-text-lg tw-font-semibold tw-text-gray-900">
                Đổi mật khẩu
              </h2>
            </div>
            <form onSubmit={handleChangePassword} className="tw-space-y-4">
              <div>
                <label className="tw-mb-1 tw-block tw-text-sm tw-font-medium tw-text-gray-700">
                  Mật khẩu hiện tại <span className="tw-text-red-500">*</span>
                </label>
                <input
                  type="password"
                  required
                  className="tw-w-full tw-rounded-md tw-border tw-border-gray-300 tw-p-2 tw-text-sm focus:tw-border-emerald-600 focus:tw-outline-none"
                  value={pwdForm.currentPassword}
                  onChange={(e) =>
                    setPwdForm({ ...pwdForm, currentPassword: e.target.value })
                  }
                  placeholder="Nhập mật khẩu đang dùng"
                />
              </div>

              <div>
                <label className="tw-mb-1 tw-block tw-text-sm tw-font-medium tw-text-gray-700">
                  Mật khẩu mới <span className="tw-text-red-500">*</span>
                </label>
                <input
                  type="password"
                  required
                  minLength={6}
                  maxLength={72}
                  className="tw-w-full tw-rounded-md tw-border tw-border-gray-300 tw-p-2 tw-text-sm focus:tw-border-emerald-600 focus:tw-outline-none"
                  value={pwdForm.newPassword}
                  onChange={(e) =>
                    setPwdForm({ ...pwdForm, newPassword: e.target.value })
                  }
                  placeholder="Tối thiểu 6 ký tự"
                />
              </div>

              <div>
                <label className="tw-mb-1 tw-block tw-text-sm tw-font-medium tw-text-gray-700">
                  Xác nhận mật khẩu mới <span className="tw-text-red-500">*</span>
                </label>
                <input
                  type="password"
                  required
                  className="tw-w-full tw-rounded-md tw-border tw-border-gray-300 tw-p-2 tw-text-sm focus:tw-border-emerald-600 focus:tw-outline-none"
                  value={pwdForm.confirmPassword}
                  onChange={(e) =>
                    setPwdForm({ ...pwdForm, confirmPassword: e.target.value })
                  }
                  placeholder="Nhập lại mật khẩu mới"
                />
              </div>

              <button
                type="submit"
                disabled={pwdSaving}
                className="button outline tw-w-full"
              >
                {pwdSaving ? 'Đang cập nhật…' : 'Cập nhật mật khẩu'}
              </button>
            </form>
          </section>
        </div>
      ) : (
        /* Lịch sử & tình trạng đơn hàng */
        <section className="panel">
          {/* Status filters */}
          <div className="tw-mb-6 tw-flex tw-flex-wrap tw-gap-2 tw-border-b tw-pb-4">
            {[
              { id: 'ALL', label: 'Tất cả' },
              { id: 'PENDING', label: 'Chờ xác nhận' },
              { id: 'CONFIRMED', label: 'Đã xác nhận' },
              { id: 'SHIPPING', label: 'Đang giao' },
              { id: 'DELIVERED', label: 'Hoàn tất' },
              { id: 'CANCELLED', label: 'Đã hủy' },
            ].map((f) => (
              <button
                key={f.id}
                type="button"
                className={`tw-rounded-full tw-px-3 tw-py-1.5 tw-text-xs tw-font-medium tw-transition-colors ${
                  orderFilter === f.id
                    ? 'tw-bg-emerald-800 tw-text-white'
                    : 'tw-bg-gray-100 tw-text-gray-700 hover:tw-bg-gray-200'
                }`}
                onClick={() => setOrderFilter(f.id)}
              >
                {f.label}
              </button>
            ))}
          </div>

          {loadingOrders ? (
            <div className="tw-py-12 tw-text-center tw-text-gray-500">
              <Clock className="tw-mx-auto tw-mb-2 tw-animate-spin" size={24} />
              Đang tải danh sách đơn hàng…
            </div>
          ) : ordersError ? (
            <div className="tw-py-8 tw-text-center tw-text-red-600">
              <AlertCircle className="tw-mx-auto tw-mb-2" size={28} />
              <p>{apiError(ordersError)}</p>
              <button
                className="button outline tw-mt-3"
                onClick={() => void refetchOrders()}
              >
                Thử lại
              </button>
            </div>
          ) : filteredOrders.length === 0 ? (
            <div className="tw-py-12 tw-text-center">
              <ShoppingBag
                className="tw-mx-auto tw-mb-3 tw-text-gray-300"
                size={48}
              />
              <h3 className="tw-text-base tw-font-medium tw-text-gray-900">
                Chưa có đơn hàng nào
              </h3>
              <p className="tw-mt-1 tw-text-sm tw-text-gray-500">
                {orderFilter === 'ALL'
                  ? 'Bạn chưa đặt mua cuốn sách nào tại EcoBook.'
                  : 'Không có đơn hàng nào trong trạng thái này.'}
              </p>
              <Link to="/#catalog" className="button tw-mt-4">
                Khám phá sách ngay
              </Link>
            </div>
          ) : (
            <div className="tw-space-y-4">
              {filteredOrders.map((order) => (
                <div
                  key={order.id}
                  className="tw-rounded-lg tw-border tw-border-gray-200 tw-bg-white tw-p-4 tw-shadow-sm tw-transition-all hover:tw-border-gray-300"
                >
                  {/* Order header */}
                  <div className="tw-flex tw-flex-wrap tw-items-center tw-justify-between tw-gap-2 tw-border-b tw-border-gray-100 tw-pb-3">
                    <div className="tw-flex tw-items-center tw-gap-3">
                      <span className="tw-font-mono tw-text-sm tw-font-bold tw-text-gray-900">
                        {order.code}
                      </span>
                      <span className="tw-text-xs tw-text-gray-500">
                        {formatDate(order.createdAt)}
                      </span>
                    </div>
                    <div className="tw-flex tw-items-center tw-gap-2">
                      <StatusPill status={order.status} />
                      <span className="tw-text-xs tw-text-gray-500">
                        {order.paymentMethod} ·{' '}
                        {order.paymentStatus === 'PAID'
                          ? 'Đã thanh toán'
                          : 'Chưa thanh toán'}
                      </span>
                    </div>
                  </div>

                  {/* Order items preview */}
                  <div className="tw-py-3">
                    <ul className="tw-space-y-1.5 tw-text-sm">
                      {order.items.map((item, idx) => (
                        <li
                          key={idx}
                          className="tw-flex tw-items-center tw-justify-between tw-text-gray-700"
                        >
                          <span className="tw-truncate tw-pr-4">
                            <strong>{item.quantity}x</strong> {item.bookTitle}
                          </span>
                          <span className="tw-whitespace-nowrap tw-font-medium">
                            {money(item.lineTotal)}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>

                  {/* Order footer */}
                  <div className="tw-flex tw-flex-wrap tw-items-center tw-justify-between tw-gap-3 tw-border-t tw-border-gray-100 tw-pt-3">
                    <div className="tw-text-sm">
                      <span className="tw-text-gray-500">Tổng thanh toán: </span>
                      <strong className="tw-text-base tw-text-emerald-800">
                        {money(order.total)}
                      </strong>{' '}
                      <span className="tw-text-xs tw-text-gray-400">
                        ({order.count} cuốn)
                      </span>
                    </div>

                    <div className="tw-flex tw-items-center tw-gap-2">
                      {order.paymentMethod === 'SEPAY' && order.paymentStatus === 'UNPAID' && order.status !== 'CANCELLED' && (
                        <Link className="button outline tw-text-xs" to={`/checkout/success?order=${order.id}`}>
                          Thanh toán chuyển khoản
                        </Link>
                      )}
                      {order.status === 'PENDING' && (
                        <button
                          type="button"
                          className="button outline tw-text-xs tw-text-red-600 hover:tw-border-red-600 hover:tw-bg-red-50"
                          onClick={() => {
                            setCancelModalOrder(order);
                            setCancelReason('');
                          }}
                        >
                          Hủy đơn
                        </button>
                      )}
                      <button
                        type="button"
                        className="button outline tw-text-xs"
                        onClick={() => setSelectedOrder(order)}
                      >
                        Chi tiết đơn <ChevronRight size={14} />
                      </button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      )}

      {/* Modal chi tiết đơn hàng */}
      {selectedOrder && (
        <Modal
          open
          title={`Chi tiết đơn hàng #${selectedOrder.code}`}
          onCancel={() => setSelectedOrder(null)}
          footer={null}
          width={720}
        >
          <div className="tw-space-y-5 tw-py-2">
            {/* Trạng thái và ngày đặt */}
            <div className="tw-flex tw-flex-wrap tw-items-center tw-justify-between tw-gap-2 tw-rounded-lg tw-bg-gray-50 tw-p-3">
              <div>
                <span className="tw-text-xs tw-text-gray-500">Thời gian đặt:</span>
                <p className="tw-text-sm tw-font-medium tw-text-gray-800">
                  {formatDate(selectedOrder.createdAt)}
                </p>
              </div>
              <div className="tw-text-right">
                <span className="tw-text-xs tw-text-gray-500">Tình trạng đơn:</span>
                <div>
                  <StatusPill status={selectedOrder.status} />
                </div>
              </div>
            </div>

            {/* Tiến trình đơn hàng trực quan */}
            <div>
              <h4 className="tw-mb-3 tw-text-xs tw-font-semibold tw-uppercase tw-tracking-wider tw-text-gray-500">
                Tiến trình đơn hàng
              </h4>
              <div className="tw-grid tw-grid-cols-4 tw-gap-2 tw-text-center">
                {[
                  {
                    step: 'PENDING',
                    name: 'Chờ duyệt',
                    icon: Clock,
                    active: true,
                  },
                  {
                    step: 'CONFIRMED',
                    name: 'Đã xác nhận',
                    icon: CheckCircle2,
                    active: ['CONFIRMED', 'SHIPPING', 'DELIVERED'].includes(
                      selectedOrder.status,
                    ),
                  },
                  {
                    step: 'SHIPPING',
                    name: 'Đang giao',
                    icon: Truck,
                    active: ['SHIPPING', 'DELIVERED'].includes(
                      selectedOrder.status,
                    ),
                  },
                  {
                    step: 'DELIVERED',
                    name: 'Hoàn tất',
                    icon: PackageCheck,
                    active: selectedOrder.status === 'DELIVERED',
                  },
                ].map((s, idx) => {
                  const Icon = s.icon;
                  const isCancelled = selectedOrder.status === 'CANCELLED';
                  const isCurrent = selectedOrder.status === s.step;
                  return (
                    <div
                      key={idx}
                      className={`tw-flex tw-flex-col tw-items-center tw-rounded-lg tw-border tw-p-2 tw-transition-all ${
                        isCancelled
                          ? 'tw-border-gray-200 tw-opacity-40'
                          : s.active
                            ? 'tw-border-emerald-600 tw-bg-emerald-50/50 tw-text-emerald-800'
                            : 'tw-border-gray-200 tw-bg-white tw-text-gray-400'
                      }`}
                    >
                      <Icon
                        size={20}
                        className={
                          s.active && !isCancelled
                            ? 'tw-text-emerald-700'
                            : 'tw-text-gray-400'
                        }
                      />
                      <span className="tw-mt-1 tw-text-xs tw-font-medium">
                        {s.name}
                      </span>
                      {isCurrent && !isCancelled && (
                        <span className="tw-mt-0.5 tw-rounded tw-bg-emerald-700 tw-px-1.5 tw-py-0.5 tw-text-[10px] tw-text-white">
                          Hiện tại
                        </span>
                      )}
                    </div>
                  );
                })}
              </div>
              {selectedOrder.status === 'CANCELLED' && (
                <div className="tw-mt-2 tw-flex tw-items-center tw-gap-2 tw-rounded-md tw-bg-red-50 tw-p-2.5 tw-text-xs tw-text-red-700">
                  <XCircle size={16} />
                  <span>Đơn hàng đã được hủy thành công.</span>
                </div>
              )}
            </div>

            {/* Thông tin giao hàng */}
            <div className="tw-rounded-lg tw-border tw-border-gray-200 tw-p-3.5">
              <h4 className="tw-mb-2 tw-text-xs tw-font-semibold tw-uppercase tw-tracking-wider tw-text-gray-500">
                Thông tin người nhận
              </h4>
              <div className="tw-grid tw-grid-cols-1 tw-gap-2 tw-text-sm md:tw-grid-cols-2">
                <div className="tw-flex tw-items-center tw-gap-2">
                  <User size={15} className="tw-text-gray-400" />
                  <strong>{selectedOrder.receiverName}</strong>
                </div>
                {selectedOrder.receiverPhone && (
                  <div className="tw-flex tw-items-center tw-gap-2">
                    <Phone size={15} className="tw-text-gray-400" />
                    <span>{selectedOrder.receiverPhone}</span>
                  </div>
                )}
                {selectedOrder.shippingAddress && (
                  <div className="tw-flex tw-items-start tw-gap-2 md:tw-col-span-2">
                    <MapPin size={15} className="tw-mt-0.5 tw-shrink-0 tw-text-gray-400" />
                    <span>{selectedOrder.shippingAddress}</span>
                  </div>
                )}
                {selectedOrder.note && (
                  <div className="tw-text-xs tw-text-gray-500 md:tw-col-span-2">
                    <em>Ghi chú: {selectedOrder.note}</em>
                  </div>
                )}
              </div>
            </div>

            {/* Bảng sản phẩm */}
            <div>
              <h4 className="tw-mb-2 tw-text-xs tw-font-semibold tw-uppercase tw-tracking-wider tw-text-gray-500">
                Danh sách sách
              </h4>
              <div className="tw-overflow-hidden tw-rounded-lg tw-border tw-border-gray-200">
                <table className="tw-w-full tw-text-left tw-text-sm">
                  <thead className="tw-bg-gray-50 tw-text-xs tw-text-gray-500">
                    <tr>
                      <th className="tw-p-2.5">Sách</th>
                      <th className="tw-p-2.5 tw-text-right">Đơn giá</th>
                      <th className="tw-p-2.5 tw-text-center">SL</th>
                      <th className="tw-p-2.5 tw-text-right">Thành tiền</th>
                    </tr>
                  </thead>
                  <tbody className="tw-divide-y tw-divide-gray-100">
                    {selectedOrder.items.map((it, idx) => (
                      <tr key={idx}>
                        <td className="tw-p-2.5 tw-font-medium tw-text-gray-800">
                          {it.bookTitle}
                        </td>
                        <td className="tw-p-2.5 tw-text-right tw-text-gray-600">
                          {money(it.unitPrice)}
                        </td>
                        <td className="tw-p-2.5 tw-text-center tw-text-gray-600">
                          {it.quantity}
                        </td>
                        <td className="tw-p-2.5 tw-text-right tw-font-medium tw-text-gray-800">
                          {money(it.lineTotal)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            {/* Tóm tắt thanh toán */}
            <div className="tw-rounded-lg tw-bg-gray-50 tw-p-3.5 tw-text-sm tw-space-y-1.5">
              <div className="tw-flex tw-justify-between tw-text-gray-600">
                <span>Tiền hàng</span>
                <span>{money(selectedOrder.subtotal)}</span>
              </div>
              {selectedOrder.discountAmount > 0 && (
                <div className="tw-flex tw-justify-between tw-text-emerald-700">
                  <span>Khuyến mãi / Giảm giá</span>
                  <span>−{money(selectedOrder.discountAmount)}</span>
                </div>
              )}
              <div className="tw-flex tw-justify-between tw-text-gray-600">
                <span>Phí vận chuyển</span>
                <span>{money(selectedOrder.shippingFee)}</span>
              </div>
              <div className="tw-flex tw-justify-between tw-border-t tw-border-gray-200 tw-pt-2 tw-text-base tw-font-bold tw-text-gray-900">
                <span>Tổng thanh toán</span>
                <span className="tw-text-emerald-800">
                  {money(selectedOrder.total)}
                </span>
              </div>
              <div className="tw-text-xs tw-text-gray-500 tw-pt-1">
                Phương thức: {selectedOrder.paymentMethod} (Thanh toán khi nhận hàng) ·{' '}
                {selectedOrder.paymentStatus === 'PAID'
                  ? 'Đã thanh toán'
                  : 'Chưa thanh toán'}
              </div>
            </div>

            {/* Hành động trong modal */}
            {selectedOrder.status === 'PENDING' && (
              <div className="tw-flex tw-justify-end tw-gap-2 tw-pt-2">
                <button
                  type="button"
                  className="button outline tw-text-red-600 hover:tw-border-red-600"
                  onClick={() => {
                    setCancelModalOrder(selectedOrder);
                    setCancelReason('');
                  }}
                >
                  Hủy đơn hàng này
                </button>
              </div>
            )}
          </div>
        </Modal>
      )}

      {/* Modal xác nhận hủy đơn */}
      {cancelModalOrder && (
        <Modal
          open
          title={`Xác nhận hủy đơn hàng #${cancelModalOrder.code}`}
          onCancel={() => setCancelModalOrder(null)}
          onOk={() =>
            cancelMutation.mutate({
              id: cancelModalOrder.id,
              reason: cancelReason,
            })
          }
          confirmLoading={cancelMutation.isPending}
          okText="Xác nhận hủy"
          cancelText="Đóng"
          okButtonProps={{ danger: true }}
        >
          <div className="tw-py-2 tw-space-y-3">
            <p className="tw-text-sm tw-text-gray-600">
              Bạn có chắc chắn muốn hủy đơn hàng này không? Sách sẽ được hoàn lại
              vào kho và mã giảm giá (nếu có) sẽ được phục hồi.
            </p>
            <div>
              <label className="tw-mb-1 tw-block tw-text-xs tw-font-medium tw-text-gray-700">
                Lý do hủy đơn (không bắt buộc):
              </label>
              <textarea
                rows={3}
                maxLength={255}
                className="tw-w-full tw-rounded-md tw-border tw-border-gray-300 tw-p-2 tw-text-sm focus:tw-border-red-500 focus:tw-outline-none"
                placeholder="Ví dụ: Đổi ý, đặt nhầm sách, muốn thay đổi địa chỉ..."
                value={cancelReason}
                onChange={(e) => setCancelReason(e.target.value)}
              />
            </div>
          </div>
        </Modal>
      )}
    </main>
  );
}
