import { Check, ShoppingBag, MapPin, CircleCheck } from 'lucide-react';

export default function CheckoutSteps({ step }: { step: number }) {
  const icons = [ShoppingBag, MapPin, CircleCheck];
  return (
    <div className="checkout-steps">
      {['Giỏ hàng', 'Thông tin & Thanh toán', 'Hoàn tất'].map((label, i) => {
        const Icon = i + 1 < step ? Check : icons[i];
        return (
          <div
            className={i + 1 <= step ? 'active' : ''}
            key={label}
          >
            <span>
              <Icon size={17} />
            </span>
            <b>{label}</b>
          </div>
        );
      })}
    </div>
  );
}
