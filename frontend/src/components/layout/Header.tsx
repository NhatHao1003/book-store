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
import { trackEvent } from '../../features/tracking/trackEvent';
import { axiosClient, apiError } from '../../api/axiosClient';
import { useQueryClient } from '@tanstack/react-query';
import { Button, Switch, message } from 'antd';
import type { SearchMode } from '../../features/search/searchTypes';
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
  const appliedMode =
    params.get('mode') === 'semantic' ? 'semantic' : 'keyword';
  const [mode, setMode] = useState<SearchMode>(appliedMode);
  useEffect(() => {
    setMode(appliedMode);
  }, [appliedMode]);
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
      setMode('keyword');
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
                if (mode === 'semantic' && !query.trim()) {
                  message.info('Vui lòng nhập nhu cầu tìm sách.');
                  return;
                }
                if (query.trim())
                  void trackEvent({
                    eventId: crypto.randomUUID(),
                    eventType: 'SEARCH_SUBMITTED',
                    query: query.trim(),
                    searchMode: mode,
                    source: 'SEARCH',
                  });
                const next = new URLSearchParams(
                  pathname === '/' ? params : undefined,
                );
                next.set('q', query.trim());
                next.set('mode', mode);
                next.delete('page');
                if (mode === 'semantic') {
                  next.delete('sort');
                  next.delete('size');
                }
                navigate('/?' + next.toString() + '#catalog', {
                  state: { scrollToCatalog: true },
                });
              }}
            >
              <Search size={18} />
              <input
                ref={searchInput}
                aria-label="Tìm kiếm sách"
                placeholder={
                  mode === 'semantic'
                    ? 'Ví dụ: sách lập trình cho người mới bắt đầu…'
                    : 'Tên sách, tác giả, thể loại, NXB hoặc mô tả…'
                }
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
            <div className="tw-mt-2 tw-flex tw-items-center tw-gap-2 tw-text-xs tw-text-muted">
              <Switch
                id="semantic-search"
                aria-label="Tìm theo nhu cầu"
                size="small"
                checked={mode === 'semantic'}
                onChange={(checked) =>
                  setMode(checked ? 'semantic' : 'keyword')
                }
              />
              <label
                htmlFor="semantic-search"
                className="tw-cursor-pointer"
              >
                Tìm theo nhu cầu
              </label>
              <span className="mobile:tw-hidden">
                ·{' '}
                {mode === 'semantic'
                  ? 'Hiểu ý nghĩa câu tìm'
                  : 'Đang tìm theo thông tin sách'}
              </span>
            </div>
          </div>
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
            {user?.role === 'ADMIN' && (
              <Link to="/admin/books">Quản trị cửa hàng</Link>
            )}
            {user ? (
              <>
                <NavLink to="/account" title="Quản lý tài khoản & Đơn hàng">
                  Tài khoản ({user.fullName})
                </NavLink>
                <button
                  className="auth-nav"
                  onClick={() => void logout()}
                >
                  Đăng xuất
                </button>
              </>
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
