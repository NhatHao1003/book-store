import { Route, Routes, Link, Outlet, Navigate } from 'react-router-dom';
import { CartProvider } from './hooks/useCart';
import Header from './components/layout/Header';
import Footer from './components/layout/Footer';
import HomePage from './pages/public/HomePage';
import BookDetailPage from './pages/public/BookDetailPage';
import CartPage from './pages/public/CartPage';
import CheckoutPage from './pages/account/CheckoutPage';
import CheckoutSuccessPage from './pages/account/CheckoutSuccessPage';
import AccountPage from './pages/account/AccountPage';
import FavoritesPage from './pages/public/FavoritesPage';
import AuthPage from './pages/public/AuthPage';
import VerifyEmailPage from './pages/public/VerifyEmailPage';
import AuthBootstrap from './components/common/AuthBootstrap';
import CartStatus from './components/common/CartStatus';
import RouteScroll from './components/common/RouteScroll';
import ChatWidget from './features/chat/ChatWidget';
import AdminRoute from './features/tracking/AdminRoute';
import AnalyticsPage from './features/tracking/AnalyticsPage';
import AdminReviewsPage from './features/reviews/AdminReviewsPage';

import AdminLayout from './features/admin/AdminLayout';
import BooksPage from './features/admin/BooksPage';
import CategoriesPage from './features/admin/CategoriesPage';
import PromotionsPage from './features/admin/PromotionsPage';
import AccountsPage from './features/admin/AccountsPage';
import OrdersPage from './features/admin/OrdersPage';
import AiPage from './features/admin/AiPage';
import StoreStatisticsPage from './features/admin/StoreStatisticsPage';

function StorefrontLayout() {
  return <><Header /><CartStatus /><div id="main-content"><Outlet /></div><Footer /><ChatWidget /></>;
}

export default function App() {
  return (
    <CartProvider>
      <AuthBootstrap />
      <RouteScroll />
      <a
        className="skip-link"
        href="#main-content"
      >
        Chuyển đến nội dung
      </a>
        <Routes>
          <Route path="/admin" element={<AdminRoute><AdminLayout /></AdminRoute>}>
            <Route index element={<Navigate to="books" replace />} />
            <Route path="books" element={<BooksPage />} />
            <Route path="categories" element={<CategoriesPage />} />
            <Route path="promotions" element={<PromotionsPage />} />
            <Route path="accounts" element={<AccountsPage />} />
            <Route path="orders" element={<OrdersPage />} />
            <Route path="ai" element={<AiPage />} />
            <Route path="analytics" element={<AnalyticsPage />} />
            <Route path="statistics" element={<StoreStatisticsPage />} />
            <Route path="reviews" element={<AdminReviewsPage />} />
          </Route>
          <Route element={<StorefrontLayout />}>
          <Route
            path="/"
            element={<HomePage />}
          />
          <Route
            path="/login"
            element={<AuthPage key="login" />}
          />
          <Route
            path="/register"
            element={
              <AuthPage
                key="register"
                registerMode
              />
            }
          />
          <Route
            path="/verify-email"
            element={<VerifyEmailPage />}
          />
          <Route
            path="/books/:id"
            element={<BookDetailPage />}
          />
          <Route
            path="/cart"
            element={<CartPage />}
          />
          <Route
            path="/checkout"
            element={<CheckoutPage />}
          />
          <Route
            path="/checkout/success"
            element={<CheckoutSuccessPage />}
          />
          <Route
            path="/account"
            element={<AccountPage />}
          />
          <Route path="/favorites" element={<FavoritesPage />} />
          <Route
            path="*"
            element={
              <main className="container inner-page empty-state">
                <h1>Không tìm thấy trang</h1>
                <Link
                  className="button"
                  to="/"
                >
                  Về trang chủ
                </Link>
              </main>
            }
          />
          </Route>
        </Routes>
    </CartProvider>
  );
}
