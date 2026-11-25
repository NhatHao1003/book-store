import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAppSelector } from '../../store/hooks';

export default function AdminRoute({ children }: { children: ReactNode }) {
  const { token, user, bootstrapError } = useAppSelector((s) => s.auth);
  const location = useLocation();
  if (!token) return <Navigate to="/login" state={{ from: location.pathname }} replace />;
  if (!user) return <main className="container inner-page" role="status">
    {bootstrapError ? <><p role="alert">Không tải được tài khoản. Hãy kiểm tra backend.</p><button className="button" onClick={() => window.location.reload()}>Thử lại</button></> : 'Đang kiểm tra tài khoản…'}
  </main>;
  if (user.role !== 'ADMIN') return <main className="container inner-page"><h1>Không có quyền truy cập</h1><p role="alert">Khu vực quản trị chỉ dành cho Admin.</p></main>;
  return children;
}
