import {
  BookOpen,
  Search,
  ShoppingBag,
  Leaf,
  ArrowRight,
  Phone,
  ChevronDown,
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
import { formatCurrency as money } from '../../utils/formatCurrency';
import { useAppSelector, useAppDispatch } from '../../store/hooks';
import { signedOut } from '../../store/authSlice';
import { axiosClient, apiError } from '../../api/axiosClient';
import { useQueryClient } from '@tanstack/react-query';
import { Button, message } from 'antd';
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
      await axiosClient.post('/auth/logout');
      dispatch(signedOut());
      client.removeQueries({ queryKey: ['order'] });
      void client.resetQueries({ queryKey: ['cart'] });
      navigate('/');
    } catch (e) {
      message.error(apiError(e));
    }
  };
  const { count, items } = useCart();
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
          <form
            className="search"
            role="search"
            onSubmit={(e) => {
              e.preventDefault();
              if ((params.get('q') ?? '') === query) {
                void client.invalidateQueries({ queryKey: ['books'] });
              }
              navigate(`/?q=${encodeURIComponent(query)}#catalog`, {
                state: { scrollToCatalog: true },
              });
            }}
          >
            <Search size={18} />
            <input
              ref={searchInput}
              aria-label="Tìm kiếm sách"
              placeholder="Tìm tên sách hoặc mô tả điều bạn muốn đọc…"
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
          <Link
            className="header-cart"
            to="/cart"
            aria-label={`Giỏ hàng: ${count} cuốn sách`}
          >
            <span className="bag-icon">
              <ShoppingBag size={23} />
              <b>{count}</b>
            </span>
            <span>
              <small>Giỏ hàng của bạn</small>
              <strong>
                {money(
                  items.reduce((n, i) => n + i.quantity * i.book.price, 0),
                )}
              </strong>
            </span>
          </Link>
        </div>
        <nav className="navigation">
          <div className="container">
            <NavLink
              to="/"
              end
            >
              <BookOpen size={16} /> Khám phá sách
            </NavLink>
            <a href="/#catalog">Sách mới phát hành</a>
            <NavLink to="/cart">Giỏ hàng</NavLink>
            <NavLink to="/checkout">Thanh toán</NavLink>
            {user ? (
              <button
                className="auth-nav"
                onClick={() => void logout()}
              >
                {user.fullName} · Đăng xuất
              </button>
            ) : (
              <NavLink to="/login">Đăng nhập</NavLink>
            )}
            <span className="eco-note">
              <Leaf size={15} /> Đọc sách, nuôi dưỡng tương lai
            </span>
            <span className="mobile-label">
              EcoBook <ChevronDown size={14} />
            </span>
          </div>
        </nav>
      </header>
    </>
  );
}
