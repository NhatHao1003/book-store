// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import FavoriteButton from './FavoriteButton';

const favorite = vi.hoisted(() => ({
  ids: [] as number[],
  toggle: vi.fn(),
  ready: true,
  authenticated: false,
}));

vi.mock('../../hooks/useFavorites', () => ({ useFavorites: () => favorite }));

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

function CurrentLocation() {
  const location = useLocation();
  return <output data-testid="location">{location.pathname}{location.search}</output>;
}

it('asks guests to sign in and provides a login/register action without saving a favorite', async () => {
  render(
    <MemoryRouter>
      <FavoriteButton id={12} title="Sách thử" />
      <CurrentLocation />
    </MemoryRouter>,
  );
  fireEvent.click(screen.getByRole('button', { name: 'Yêu thích Sách thử' }));

  expect(await screen.findByText('Hãy đăng nhập để sử dụng tính năng yêu thích')).toBeTruthy();
  expect(favorite.toggle).not.toHaveBeenCalled();

  await userEvent.setup().click(screen.getByRole('button', { name: 'Đăng nhập / Đăng ký' }));
  expect(screen.getByTestId('location').textContent).toBe('/login?redirect=%2Fbooks%2F12');
});
