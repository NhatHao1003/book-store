import {
  ArrowRight,
  BookOpen,
  Brain,
  BriefcaseBusiness,
  ChevronRight,
  Code,
  GraduationCap,
  Leaf,
  ShieldCheck,
  Sparkles,
  Truck,
  Feather,
} from 'lucide-react';
import { useEffect, useState } from 'react';
import CatalogFilters from '../../features/search/CatalogFilters';
import { useSearchParams } from 'react-router-dom';
import { useCategories, useBooks } from '../../hooks/useCatalog';
import { apiError } from '../../api/axiosClient';
import BookCover from '../../components/book/BookCover';
import BookCard from '../../components/book/BookCard';
import ForYouSection from '../../features/recommendations/ForYouSection';

const categoryIcons = [
  BookOpen,
  Brain,
  Feather,
  BriefcaseBusiness,
  GraduationCap,
  Code,
  Sparkles,
];

export default function HomePage() {
  const [params, setParams] = useSearchParams();
  const requestedCategory = params.get('category') ?? 'Tất cả sách';
  const query = params.get('q') ?? '';
  const requestedSort = params.get('sort');
  const sort = query.trim() && (!requestedSort || requestedSort === 'featured')
    ? 'relevance' : requestedSort ?? 'featured';
  useEffect(() => {
    if (!params.has('mode') && !(query.trim() && requestedSort === 'featured')) return;
    setParams(previous => {
      const next = new URLSearchParams(previous);
      next.delete('mode');
      if (query.trim() && requestedSort === 'featured') next.set('sort', 'relevance');
      return next;
    }, { replace: true, preventScrollReset: true });
  }, [params, query, requestedSort, setParams]);
  const categoryQuery = useCategories();
  const invalidCategory = categoryQuery.isSuccess && !categoryQuery.isFetching && requestedCategory !== 'Tất cả sách' && !categoryQuery.data?.some(c => c.name === requestedCategory);
  const category = invalidCategory ? 'Tất cả sách' : requestedCategory;
  const [categoryNotice, setCategoryNotice] = useState(false);
  useEffect(() => {
    if (!invalidCategory) return;
    setParams(previous => { const next = new URLSearchParams(previous); next.delete('category'); return next; }, { replace: true, preventScrollReset: true });
    setCategoryNotice(true);
  }, [invalidCategory, setParams]);
  const categories = [
    'Tất cả sách',
    ...(categoryQuery.data ?? []).map((c) => c.name),
  ];
  const categoryId = categoryQuery.data?.find((c) => c.name === category)?.id;
  const page = Math.max(0, Number(params.get('page')) || 0);
  const minPrice = params.get('minPrice')
    ? Number(params.get('minPrice'))
    : undefined;
  const maxPrice = params.get('maxPrice')
    ? Number(params.get('maxPrice'))
    : undefined;
  const inStock = params.get('inStock') === 'true';
  const bookQuery = useBooks({
    q: query,
    categoryId,
    minPrice,
    maxPrice,
    inStock,
    sort,
    page,
  });
  const totalPages = bookQuery.data?.totalPages ?? 0;
  const totalItems = bookQuery.data?.totalItems ?? 0;
  const metadata = bookQuery.data?.search;
  const effectiveSort = metadata?.effectiveSort ?? sort;
  const books = bookQuery.data?.items ?? [];
  const selectCategory = (value: string) => {
    const next = new URLSearchParams(params);
    next.set('category', value);
    next.delete('page');
    setParams(next, { preventScrollReset: true });
  };
  const filtered = books;
  return (
    <main className="container home">
      <section
        className={`
          hero-layout tw-grid tw-grid-cols-[265px_1fr] tw-gap-5
          compact:tw-grid-cols-[220px_1fr] tablet:tw-grid-cols-[1fr]
        `}
      >
        <aside className="category-sidebar panel">
          <h2>
            <BookOpen size={18} /> Danh mục sách
          </h2>
          <div className="sidebar-list">
            {categories.map((c, i) => {
              const Icon = categoryIcons[i % categoryIcons.length];
              return (
                <button
                  className={category === c ? 'selected' : ''}
                  key={c}
                  onClick={() => {
                    selectCategory(c);
                    document
                      .getElementById('catalog')
                      ?.scrollIntoView({ behavior: 'smooth' });
                  }}
                >
                  <Icon size={16} />
                  <span>{c}</span>
                  <ChevronRight size={14} />
                </button>
              );
            })}
          </div>
          <div className="sidebar-note">
            <Leaf size={22} />
            <strong>Một ngày, vài trang sách</strong>
            <p>Chậm lại một chút, khám phá thêm một thế giới.</p>
          </div>
        </aside>
        <div className="hero">
          <div className="hero-content">
            <div className="hero-eyebrow">
              <span>MÙA CẢM HỨNG MỚI</span>
              <small>Cùng đọc, cùng lớn lên</small>
            </div>
            <h1>
              Đại Tiệc Sách
              <br />
              <em>Tri Thức Xanh</em>
            </h1>
            <p>
              Mở một trang sách, chạm một thế giới.
              <br />
              Khám phá những cuốn sách hay và tìm cảm hứng
              <br className="desktop-break" /> cho hành trình của riêng bạn.
            </p>
            <a
              className="button yellow"
              href="#catalog"
            >
              Khám phá ngay <ArrowRight size={18} />
            </a>
            <div className="hero-caption">
              <span /> Những cuốn sách nhỏ. Những thay đổi lớn.
            </div>
          </div>
          <div
            className="hero-books"
            aria-hidden="true"
          >
            <div className="back-book">
              {books[1] && <BookCover book={books[1]} />}
            </div>
            <div className="front-book">
              {books[0] && <BookCover book={books[0]} />}
            </div>
            <div className="hero-seal">
              SÁCH HAY
              <br />
              <b>MỖI NGÀY</b>
              <Leaf size={17} />
            </div>
          </div>
          <div className="hero-benefits">
            <span>
              <ShieldCheck /> Sách chọn lọc chất lượng
            </span>
            <span>
              <Truck /> Miễn phí vận chuyển từ 300k
            </span>
            <span>
              <Leaf /> Nuôi dưỡng thói quen đọc
            </span>
          </div>
        </div>
      </section>
      <section className="category-section panel">
        <div className="section-heading">
          <div>
            <span className="eyebrow">CHỌN MỘT ĐIỀU BẠN YÊU</span>
            <h2>Thế giới sách dành cho bạn</h2>
          </div>
          <BookOpen className="heading-icon" />
        </div>
        <div
          className={`
            category-tiles tw-grid tw-grid-cols-[repeat(6,_1fr)] tw-gap-3
            compact:tw-gap-2 tablet:tw-grid-cols-[repeat(3,_1fr)]
            tablet:tw-gap-[10px]
          `}
        >
          {categories.slice(1).map((c, i) => {
            const Icon = categoryIcons[(i + 1) % categoryIcons.length];
            return (
              <button
                className={category === c ? 'active' : ''}
                key={c}
                onClick={() => {
                  selectCategory(c);
                  document
                    .getElementById('catalog')
                    ?.scrollIntoView({ behavior: 'smooth' });
                }}
              >
                <span>
                  <Icon size={25} />
                </span>
                <strong>{c}</strong>
                <small>
                  Khám phá ngay <ArrowRight size={11} />
                </small>
              </button>
            );
          })}
        </div>
      </section>
      <section
        id="catalog"
        className="catalog panel"
      >
        {categoryNotice && <p role="status">Thể loại đã thay đổi hoặc không còn tồn tại. Đã bỏ lọc thể loại.</p>}
        <div className="section-heading">
          <div>
            <span className="eyebrow">
              <Sparkles size={13} /> ĐƯỢC CHỌN BẰNG CẢ TÂM HUYẾT
            </span>
            <h2>
              {query
                ? `Kết quả cho “${query}”`
                : category === 'Tất cả sách'
                  ? (sort === 'featured' ? 'Sách nổi bật' : 'Những cuốn sách đáng đọc')
                  : category}
            </h2>
            <p>
              {metadata?.message || 'Một chút tri thức, một chút cảm hứng cho mỗi ngày.'}
            </p>
          </div>
          <select
              aria-label="Sắp xếp sách"
              value={effectiveSort}
              onChange={(e) => {
                const next = new URLSearchParams(params);
                next.set('sort', e.target.value);
                next.delete('page');
                setParams(next, {
                  preventScrollReset: true,
                });
              }}
            >
              <option value="newest">Mới nhất</option>
              {query.trim() ? <option value="relevance">Phù hợp nhất</option> : <option value="featured">Nổi bật trong 30 ngày</option>}
              <option value="title_asc">Tên sách A–Z</option>
              <option value="price_asc">Giá thấp đến cao</option>
              <option value="price_desc">Giá cao đến thấp</option>
            </select>
        </div>
        {!bookQuery.isPending && !bookQuery.isError && metadata?.totalRelation === 'CANDIDATE_WINDOW' && (
          <p role="status">Hiển thị {totalItems} sách phù hợp{metadata.candidateLimit ? ' · Giới hạn tối đa ' + metadata.candidateLimit + ' sách' : ''}{metadata.truncated ? ' · Có thể còn sách phù hợp ngoài danh sách này.' : '.'} Sắp xếp áp dụng trong danh sách này.</p>
        )}
        {!bookQuery.isPending && !bookQuery.isError && metadata?.totalRelation === 'EXACT' && <p>{totalItems} đầu sách</p>}
        <CatalogFilters
          categories={categoryQuery.data ?? []}
          params={params}
          onChange={(next) => setParams(next, { preventScrollReset: true })}
        />
        {bookQuery.isPending ? (
          <p role="status">Đang tải sách…</p>
        ) : bookQuery.isError || categoryQuery.isError ? (
          <div className="empty-state">
            <p role="alert">
              {apiError(bookQuery.error ?? categoryQuery.error)}
            </p>
            <button
              className="button"
              onClick={() => {
                void bookQuery.refetch();
                void categoryQuery.refetch();
              }}
            >
              Thử lại
            </button>

          </div>
        ) : filtered.length ? (
          <div
            className={`
              book-grid tw-grid tw-grid-cols-[repeat(5,_minmax(0,_1fr))]
              tw-gap-4 below-xl:tw-grid-cols-[repeat(4,_minmax(0,_1fr))]
              below-lg:tw-grid-cols-[repeat(3,_minmax(0,_1fr))]
              below-lg:tw-gap-[14px]
              below-md:tw-grid-cols-[repeat(2,_minmax(0,_1fr))]
              below-md:tw-gap-3 narrow:tw-gap-2
            `}
          >
            {filtered.map((book) => (
              <BookCard
                key={book.id}
                book={book}
              />
            ))}
          </div>
        ) : (
          <div className="empty-state">
            <SearchEmpty />
            <h3>Chưa tìm thấy cuốn sách phù hợp</h3>
            <p>Thử một từ khóa khác hoặc bỏ bớt bộ lọc nhé.</p>
            <button
              className="button"
              onClick={() => setParams({})}
            >
              Xem tất cả sách
            </button>
          </div>
        )}
        {!bookQuery.isError && totalPages > 1 && (
          <div className="pagination">
            <button
              disabled={page === 0 || bookQuery.isFetching}
              onClick={() => {
                const next = new URLSearchParams(params);
                next.set('page', String(page - 1));
                setParams(next, {
                  preventScrollReset: true,
                });
              }}
            >
              Trang trước
            </button>
            <span>
              Trang {page + 1} / {totalPages}
            </span>
            <button
              disabled={page + 1 >= (totalPages ?? 0) || bookQuery.isFetching}
              onClick={() => {
                const next = new URLSearchParams(params);
                next.set('page', String(page + 1));
                setParams(next, {
                  preventScrollReset: true,
                });
              }}
            >
              Trang sau
            </button>
          </div>
        )}
      </section>
      <ForYouSection />
      <section className="reading-banner">
        <span className="banner-icon">
          <BookOpen size={48} />
        </span>
        <div>
          <span className="eyebrow">GÓC NHỎ CHO TÂM HỒN</span>
          <h2>Hôm nay, bạn đã đọc sách chưa?</h2>
          <p>Không cần một lý do đặc biệt để bắt đầu một cuốn sách hay.</p>
        </div>
        <a
          className="button outline"
          href="#catalog"
        >
          Tìm cuốn sách của bạn <ArrowRight size={16} />
        </a>
      </section>
    </main>
  );
}

function SearchEmpty() {
  return (
    <BookOpen
      size={46}
      strokeWidth={1}
    />
  );
}
