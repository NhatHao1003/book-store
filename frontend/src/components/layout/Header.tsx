import {
  BookOpen,
  Search,
  ShoppingBag,
  Leaf,
  ArrowRight,
  Phone,
  Heart,
  UserRound,
  Lock,
  LogOut,
  X,
} from 'lucide-react';
import {
  Link,
  NavLink,
  useLocation,
  useNavigate,
  useSearchParams,
} from 'react-router-dom';
import { useCart } from '../../hooks/useCart';
import { useAppSelector, useAppDispatch } from '../../store/hooks';
import { signedOut } from '../../store/authSlice';
import { trackEvent } from '../../features/tracking/trackEvent';
import { axiosClient, apiError } from '../../api/axiosClient';
import { useQueryClient } from '@tanstack/react-query';
import { Button, Dropdown, message } from 'antd';
import { useFavorites } from '../../hooks/useFavorites';
import { useEffect, useLayoutEffect, useRef, useState } from 'react';

export function Logo() {
  return (
    <Link
      className="logo"
      to="/"
      aria-label="EcoBook — Trang chủ"
    >
      <span className="logo-symbol">
        <BookOpen size={26} />
      </span>
      <span>
        <b>
          Eco<span>Book</span>
        </b>
        <small>TRI THỨC XANH & SỐNG ĐẸP</small>
      </span>
    </Link>
  );
}

export default function Header() {
  const headerRef = useRef<HTMLElement>(null);

  useLayoutEffect(() => {
    const header = headerRef.current;
    if (!header) return;

    const measure = () => {
      document.documentElement.style.setProperty(
        '--site-header-height',
        `${header.getBoundingClientRect().height}px`,
      );
    };
    measure();

    const observer =
      typeof ResizeObserver === 'undefined'
        ? undefined
        : new ResizeObserver(measure);
    observer?.observe(header);
    window.addEventListener('resize', measure);

    return () => {
      observer?.disconnect();
      window.removeEventListener('resize', measure);
      document.documentElement.style.removeProperty('--site-header-height');
    };
  }, []);

  const user = useAppSelector((s) => s.auth.user);
  const dispatch = useAppDispatch();
  const client = useQueryClient();
  const logout = async () => {
    try {
      await client.cancelQueries({ queryKey: ['cart'] });
      await axiosClient.post('/auth/logout');
      await client.cancelQueries({ queryKey: ['recommendations'] });
      dispatch(signedOut());
      client.removeQueries({ queryKey: ['recommendations'] });
      client.removeQueries({ queryKey: ['order'] });
      client.removeQueries({ queryKey: ['cart'] });
      await client.cancelQueries({ queryKey: ['my-orders'] });
      client.removeQueries({ queryKey: ['my-orders'] });
      navigate('/');
    } catch (e) {
      message.error(apiError(e));
    }
  };
  const { count } = useCart();
  const { ids: favorites } = useFavorites();
  const navigate = useNavigate();
  const { pathname, hash } = useLocation();
  const [params] = useSearchParams();
  const appliedQuery = params.get('q') ?? '';
  const [query, setQuery] = useState(appliedQuery);
  const searchInput = useRef<HTMLInputElement>(null);

  useEffect(() => {
    setQuery(appliedQuery);
  }, [appliedQuery]);

  const clearSearch = () => {
    setQuery('');
    if (pathname === '/' && params.has('q')) {
      const next = new URLSearchParams(params);
      next.delete('q');
      next.delete('mode');
      next.delete('page');
      if (next.get('sort') === 'relevance') {
        next.delete('sort');
      }
      navigate(
        { pathname, search: next.toString(), hash },
        {
          preventScrollReset: true,
        },
      );
    }
    searchInput.current?.focus({ preventScroll: true });
  };
  return (
    <>
      <div className="announcement">
        <div className="container">
          <span>
            <b>MÙA ĐỌC SÁCH</b> <Leaf size={13} /> Một cuốn sách hay, một khởi
            đầu xanh.
          </span>
          <span>
            <Phone size={12} /> Hỗ trợ bạn trên hành trình đọc sách
          </span>
        </div>
      </div>
      <header
        ref={headerRef}
        className="site-header tw-sticky tw-top-0 tw-z-40 tw-shadow-sm"
      >
        <div
          className={`
            container header-main tw-flex tw-items-center tw-gap-6 tw-py-2.5
            compact:tw-gap-4 tablet:tw-gap-2 tablet:tw-flex-wrap
            tablet:tw-justify-between tablet:tw-py-2
          `}
        >
          <Logo />
          <div className="tw-min-w-0 tw-flex-1 tablet:tw-order-3 tablet:tw-basis-full">
            <form
              className="search"
              role="search"
              onSubmit={(e) => {
                e.preventDefault();
                if ((params.get('q') ?? '') === query) {
                  void client.invalidateQueries({ queryKey: ['books'] });
                }
                if (query.trim())
                  void trackEvent({
                    eventId: crypto.randomUUID(),
                    eventType: 'SEARCH_SUBMITTED',
                    query: query.trim(),
                    source: 'SEARCH',
                  });
                const next = new URLSearchParams(
                  pathname === '/' ? params : undefined,
                );
                next.set('q', query.trim());
                next.delete('mode');
                next.delete('page');
                if (query.trim() && next.get('sort') === 'featured') next.set('sort', 'relevance');
                if (!query.trim() && next.get('sort') === 'relevance') next.delete('sort');
                navigate('/?' + next.toString() + '#catalog', {
                  state: { scrollToCatalog: true },
                });
              }}
            >
              <Search size={18} />
              <input
                ref={searchInput}
                aria-label="Tìm kiếm sách"
                placeholder="Tên sách, tác giả hoặc mô tả cuốn sách bạn muốn tìm…"
                maxLength={500}
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
              {query && (
                <Button
                  type="text"
                  htmlType="button"
                  className="search-clear"
                  aria-label="Xóa tìm kiếm"
                  title="Xóa tìm kiếm"
                  icon={<X size={16} />}
                  onClick={clearSearch}
                />
              )}
              <button type="submit">
                Tìm kiếm <ArrowRight size={16} />
              </button>
            </form>
          </div>
          <div className="header-actions" role="group" aria-label="Tiện ích cá nhân">
            <Link className="header-action" to="/favorites" aria-label="Yêu thích">
              <span className="bag-icon"><Heart size={22} />{favorites.length > 0 && <b>{favorites.length}</b>}</span>
              <span className="header-action-label">Yêu thích</span>
            </Link>
            <Link className="header-action" to="/cart" aria-label={`Giỏ hàng: ${count} cuốn sách`}>
              <span className="bag-icon"><ShoppingBag size={22} /><b>{count}</b></span>
              <span className="header-action-label">Giỏ hàng</span>
            </Link>
            {user ? (
              <Dropdown trigger={['click']} placement="bottomRight" menu={{ items: [
                { key: 'profile', icon: <UserRound size={16} />, label: <Link to="/account?tab=profile">Thông tin cá nhân</Link> },
                { key: 'orders', icon: <ShoppingBag size={16} />, label: <Link to="/account?tab=orders">Đơn hàng của tôi</Link> },
                { key: 'password', icon: <Lock size={16} />, label: <Link to="/account?tab=password">Đổi mật khẩu</Link> },
                ...(user.role === 'ADMIN' ? [{ key: 'admin', label: <Link to="/admin/books">Quản trị cửa hàng</Link> }] : []),
                { type: 'divider' },
                { key: 'logout', icon: <LogOut size={16} />, label: 'Đăng xuất', onClick: () => {
                  if (pathname === '/account') {
                    document.getElementById('account-logout')?.click();
                  } else void logout();
                } },
              ] }}>
                <button type="button" className="header-action" aria-label="Tài khoản" aria-haspopup="menu" title={user.fullName}>
                  <UserRound size={22} /><span className="header-action-label">Tài khoản</span>
                </button>
              </Dropdown>
            ) : <Link className="header-action" to="/login?redirect=/account" aria-label="Tài khoản"><UserRound size={22} /><span className="header-action-label">Tài khoản</span></Link>}
          </div>
        </div>
        <nav className="navigation">
          <div className="container">
            <NavLink to="/" end><BookOpen size={16} /> Khám phá sách</NavLink>
            <a href="/#catalog">Sách mới phát hành</a>

          </div>
        </nav>
      </header>
    </>
  );
}
