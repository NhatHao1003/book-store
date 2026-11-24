import { Route, Routes, Link } from 'react-router-dom';
import { CartProvider } from './hooks/useCart';
import Header from './components/layout/Header';
import Footer from './components/layout/Footer';
import HomePage from './pages/public/HomePage';
import BookDetailPage from './pages/public/BookDetailPage';
import CartPage from './pages/public/CartPage';
import CheckoutPage from './pages/account/CheckoutPage';
import CheckoutSuccessPage from './pages/account/CheckoutSuccessPage';
import AuthPage from './pages/public/AuthPage';
import AuthBootstrap from './components/common/AuthBootstrap';
import CartStatus from './components/common/CartStatus';
import RouteScroll from './components/common/RouteScroll';
import ChatWidget from './features/chat/ChatWidget';
import AdminRoute from './features/tracking/AdminRoute';
import AnalyticsPage from './features/tracking/AnalyticsPage';
import AdminReviewsPage from './features/reviews/AdminReviewsPage';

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
      <Header />
      <CartStatus />
      <div id="main-content">
        <Routes>
          <Route path="/admin/analytics" element={<AdminRoute><AnalyticsPage /></AdminRoute>} />
          <Route path="/admin/reviews" element={<AdminRoute><AdminReviewsPage /></AdminRoute>} />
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
        </Routes>
      </div>
      <Footer />
      <ChatWidget />
    </CartProvider>
  );
}
