import { useState } from 'react';
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import {
  BookOpen,
  Users,
  Package,
  Plug,
  ChartNoAxesCombined,
  ArrowUpRight,
  LogOut,
} from 'lucide-react';
import { useQueryClient } from '@tanstack/react-query';
import { Logo } from '../../components/layout/Header';
import { useAppDispatch, useAppSelector } from '../../store/hooks';
import { signedOut } from '../../store/authSlice';
import { apiError, axiosClient } from '../../api/axiosClient';
import './admin.css';

const links = [
  { to: '/admin/books', label: 'Sách', icon: BookOpen },
  { to: '/admin/categories', label: 'Thể loại', icon: BookOpen },
  { to: '/admin/promotions', label: 'Khuyến mãi', icon: Package },
  { to: '/admin/accounts', label: 'Tài khoản', icon: Users },
  { to: '/admin/orders', label: 'Đơn hàng', icon: Package },
  { to: '/admin/ai', label: 'Tích hợp AI', icon: Plug },
  { to: '/admin/analytics', label: 'Thống kê', icon: ChartNoAxesCombined },
  { to: '/admin/reviews', label: 'Đánh giá sách', icon: BookOpen },
];
export default function AdminLayout() {
  const user = useAppSelector((s) => s.auth.user);
  const dispatch = useAppDispatch();
  const navigate = useNavigate();
  const client = useQueryClient();
  const [error, setError] = useState('');
  const [leaving, setLeaving] = useState(false);
  async function logout() {
    setLeaving(true);
    setError('');
    try {
      await client.cancelQueries({ queryKey: ['cart'] });
      await axiosClient.post('/auth/logout');
      await client.cancelQueries({ queryKey: ['recommendations'] });
      dispatch(signedOut());
      client.removeQueries({ queryKey: ['recommendations'] });
      client.removeQueries({ queryKey: ['admin'] });
      client.removeQueries({ queryKey: ['order'] });
      client.removeQueries({ queryKey: ['cart'] });
      navigate('/');
    } catch (e) {
      setError(apiError(e));
    } finally {
      setLeaving(false);
    }
  }
  return (
    <div className="admin-workspace">
      <header className="admin-header">
        <div className="admin-brand">
          <Logo />
          <span className="admin-header-label">GÓC QUẢN TRỊ</span>
        </div>
        <div className="admin-user">
          <Link to="/">
            Xem cửa hàng <ArrowUpRight size={14} />
          </Link>
          <span>{user?.fullName}</span>
          <button
            className="admin-icon-button"
            title="Đăng xuất"
            aria-label="Đăng xuất"
            disabled={leaving}
            onClick={() => void logout()}
          >
            <LogOut size={18} />
          </button>
        </div>
      </header>
      <div className="admin-shell">
        <aside className="admin-sidebar">
          <p className="admin-sidebar-caption">VẬN HÀNH CỬA HÀNG</p>
          <nav aria-label="Quản trị">
            {links.map(({ to, label, icon: Icon }) => (
              <NavLink
                key={to}
                to={to}
              >
                <Icon size={18} />
                <span>{label}</span>
              </NavLink>
            ))}
          </nav>
          <div className="admin-sidebar-note">
            <BookOpen size={23} />
            <p>
              Một không gian gọn gàng
              <br />
              cho công việc mỗi ngày.
            </p>
            <small>EcoBook · Tri thức xanh</small>
          </div>
        </aside>
        <main
          id="main-content"
          className="admin-content"
        >
          {error && (
            <p
              role="alert"
              className="admin-error"
            >
              {error}
            </p>
          )}
          <Outlet />
        </main>
      </div>
    </div>
  );
}
