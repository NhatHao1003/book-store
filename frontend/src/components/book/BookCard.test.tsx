// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import {
  MemoryRouter,
  Route,
  Routes,
  useLocation,
  useNavigate,
} from 'react-router-dom';
import BookCard from './BookCard';
import type { Book } from '../../types/book';
vi.mock('../../store/hooks', () => ({ useAppSelector: () => undefined }));

vi.mock('../../hooks/useCart', () => ({
  useCart: () => ({ add: vi.fn(), items: [], busy: false }),
}));

const book: Book = {
  id: 4,
  title: 'Lập trình',
  subtitle: '',
  author: 'Tác giả',
  category: 'Công nghệ',
  price: 10,
  originalPrice: 20,
  color: '#000',
  accent: '#fff',
  stock: 1,
  rating: '4.5',
  reviewCount: 2,
  tag: 'Sách mới',
};

function DetailSource() {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output>{String(location.state?.trackingSource)}</output>
      <button onClick={() => navigate('/')}>Quay lại</button>
    </>
  );
}

afterEach(cleanup);

it('overrides search tracking source on both detail links when requested', async () => {
  render(
    <MemoryRouter initialEntries={['/?q=Java']}>
      <Routes>
        <Route
          path="/"
          element={
            <BookCard
              book={book}
              trackingSource="CATALOG"
            />
          }
        />
        <Route
          path="/books/:id"
          element={<DetailSource />}
        />
      </Routes>
    </MemoryRouter>,
  );
  const links = screen.getAllByRole('link');
  fireEvent.click(links[0]);
  expect(await screen.findByText('CATALOG')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Quay lại' }));
  fireEvent.click(screen.getByRole('link', { name: 'Lập trình' }));
  expect(await screen.findByText('CATALOG')).toBeTruthy();
});
