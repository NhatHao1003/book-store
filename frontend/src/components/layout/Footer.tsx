import { BookOpen, Leaf, ShieldCheck, Truck } from 'lucide-react';
import { Link } from 'react-router-dom';
import { Logo } from './Header';

export default function Footer() {
  return (
    <>
      <div className="service-strip container">
        <div>
          <BookOpen />
          <span>
            <strong>Sách hay, chọn lọc</strong>
            <small>Đồng hành cùng tri thức</small>
          </span>
        </div>
        <div>
          <Truck />
          <span>
            <strong>Giao hàng tận nơi</strong>
            <small>Miễn phí cho đơn từ 300.000 ₫</small>
          </span>
        </div>
        <div>
          <ShieldCheck />
          <span>
            <strong>Thanh toán an tâm</strong>
            <small>Trả tiền khi nhận sách</small>
          </span>
        </div>
        <div>
          <Leaf />
          <span>
            <strong>Cảm hứng sống xanh</strong>
            <small>Bắt đầu từ những trang sách</small>
          </span>
        </div>
      </div>
      <footer>
        <div
          className={`
            container footer-grid tw-grid tw-grid-cols-[1.5fr_1fr_1fr]
            tw-gap-[70px] tw-pb-[25px] tablet:tw-grid-cols-[1fr_1fr]
            tablet:tw-gap-[25px]
          `}
        >
          <div>
            <Logo />
            <p>
              Mỗi trang sách là một hạt mầm.
              <br />
              Cùng EcoBook gieo tri thức, nuôi dưỡng tâm hồn
              <br />
              và khám phá những điều tốt đẹp mỗi ngày.
            </p>
          </div>
          <div>
            <h3>Khám phá EcoBook</h3>
            <Link to="/">Trang chủ</Link>
            <a href="/#catalog">Tủ sách của chúng mình</a>
            <Link to="/cart">Giỏ hàng của bạn</Link>
          </div>
          <div>
            <h3>Hành trình mua sách</h3>
            <p>1. Chọn cuốn sách yêu thích</p>
            <p>2. Kiểm tra giỏ hàng</p>
            <p>3. Điền thông tin và đặt sách</p>
          </div>
        </div>
        <div
          className={`
            container footer-bottom tw-flex tw-justify-between tw-text-[12px]
            tw-text-muted tw-py-5 tablet:tw-gap-[15px] tablet:tw-flex-col
          `}
        >
          <span>© 2026 EcoBook. Tri thức xanh & Sống đẹp.</span>
          <span>Danh mục sách và giỏ hàng được cập nhật từ cửa hàng</span>
        </div>
      </footer>
    </>
  );
}
