import { useState } from 'react';
import {
  Badge,
  Button,
  Checkbox,
  Drawer,
  InputNumber,
  Select,
  Tag,
} from 'antd';
import { SlidersHorizontal } from 'lucide-react';
import type { Category } from '../../api/contracts';

const allBooks = 'Tất cả sách';
const prices = [
  { label: 'Dưới 100.000đ', min: null, max: 99999 },
  { label: '100.000 – 200.000đ', min: 100000, max: 200000 },
  { label: '200.000 – 300.000đ', min: 200000, max: 300000 },
  { label: 'Trên 300.000đ', min: 300001, max: null },
];
const money = new Intl.NumberFormat('vi-VN');

interface Filters {
  category: string;
  min: number | null;
  max: number | null;
  inStock: boolean;
}

interface Props {
  categories: Category[];
  params: URLSearchParams;
  onChange: (params: URLSearchParams) => void;
}

function readFilters(params: URLSearchParams): Filters {
  const price = (key: string) => {
    const value = params.get(key);
    return value && Number.isFinite(Number(value)) ? Number(value) : null;
  };
  return {
    category: params.get('category') ?? allBooks,
    min: price('minPrice'),
    max: price('maxPrice'),
    inStock: params.get('inStock') === 'true',
  };
}

export default function CatalogFilters({
  categories,
  params,
  onChange,
}: Props) {
  const applied = readFilters(params);
  const [open, setOpen] = useState(false);
  const [draft, setDraft] = useState(applied);
  const count =
    Number(applied.category !== allBooks) +
    Number(applied.min !== null || applied.max !== null) +
    Number(applied.inStock);
  const invalidRange =
    draft.min !== null && draft.max !== null && draft.min > draft.max;

  const apply = (filters: Filters) => {
    const next = new URLSearchParams(params);
    next.delete('page');
    if (filters.category !== allBooks) {
      next.set('category', filters.category);
    } else {
      next.delete('category');
    }
    if (filters.min !== null) {
      next.set('minPrice', String(filters.min));
    } else {
      next.delete('minPrice');
    }
    if (filters.max !== null) {
      next.set('maxPrice', String(filters.max));
    } else {
      next.delete('maxPrice');
    }
    if (filters.inStock) {
      next.set('inStock', 'true');
    } else {
      next.delete('inStock');
    }
    onChange(next);
  };

  const priceLabel =
    applied.min !== null && applied.max !== null
      ? money.format(applied.min) + ' – ' + money.format(applied.max) + 'đ'
      : applied.min !== null
        ? 'Từ ' + money.format(applied.min) + 'đ'
        : 'Đến ' + money.format(applied.max ?? 0) + 'đ';

  return (
    <div className="tw-my-4">
      <div className="tw-flex tw-items-center tw-justify-between tw-gap-3">
        <div className="tw-flex tw-min-w-0 tw-items-center tw-gap-3">
          <Badge
            count={count}
            size="small"
            color="#047857"
          >
            <Button
              icon={<SlidersHorizontal size={17} />}
              onClick={() => {
                setDraft(readFilters(params));
                setOpen(true);
              }}
            >
              Bộ lọc
            </Button>
          </Badge>
          <span className="tw-text-sm tw-text-muted mobile:tw-hidden">
            {count
              ? count + ' điều kiện đang áp dụng'
              : 'Chọn khoảng giá và sách còn hàng'}
          </span>
        </div>
        {count > 0 && (
          <Button
            type="link"
            size="small"
            onClick={() =>
              apply({
                category: allBooks,
                min: null,
                max: null,
                inStock: false,
              })
            }
          >
            Xóa bộ lọc
          </Button>
        )}
      </div>
      {count > 0 && (
        <div
          className="tw-mt-3 tw-flex tw-flex-wrap tw-gap-2"
          aria-label="Bộ lọc đang áp dụng"
        >
          {applied.category !== allBooks && (
            <Tag
              closable
              onClose={() => apply({ ...applied, category: allBooks })}
            >
              {applied.category}
            </Tag>
          )}
          {(applied.min !== null || applied.max !== null) && (
            <Tag
              closable
              onClose={() => apply({ ...applied, min: null, max: null })}
            >
              {priceLabel}
            </Tag>
          )}
          {applied.inStock && (
            <Tag
              closable
              onClose={() => apply({ ...applied, inStock: false })}
            >
              Chỉ sách còn hàng
            </Tag>
          )}
        </div>
      )}
      <Drawer
        title="Bộ lọc sách"
        open={open}
        width="min(440px, 100vw)"
        onClose={() => setOpen(false)}
        styles={{
          body: { padding: '0 24px' },
          footer: { padding: '16px 24px' },
        }}
        footer={
          <div className="tw-flex tw-items-center tw-justify-between tw-gap-3">
            <Button
              type="text"
              onClick={() =>
                setDraft({
                  category: allBooks,
                  min: null,
                  max: null,
                  inStock: false,
                })
              }
            >
              Xóa tất cả
            </Button>
            <Button
              type="primary"
              disabled={invalidRange}
              onClick={() => {
                apply(draft);
                setOpen(false);
              }}
            >
              Xem kết quả
            </Button>
          </div>
        }
      >
        <p className="tw-mt-5 tw-text-sm tw-text-muted">
          Chọn điều kiện rồi bấm Xem kết quả để áp dụng.
        </p>
        <section className="tw-py-4">
          <label
            htmlFor="filter-category"
            className="tw-mb-3 tw-block tw-font-semibold tw-text-forest"
          >
            Thể loại
          </label>
          <Select
            id="filter-category"
            aria-label="Thể loại trong bộ lọc"
            className="tw-w-full"
            showSearch
            optionFilterProp="label"
            value={draft.category}
            options={[
              { value: allBooks, label: 'Toàn bộ thể loại' },
              ...categories.map((category) => ({
                value: category.name,
                label: category.name,
              })),
            ]}
            onChange={(category) => setDraft({ ...draft, category })}
          />
        </section>
        <section className="tw-border-t tw-border-line tw-py-5">
          <h3>Khoảng giá</h3>
          <div className="tw-mb-5 tw-grid tw-grid-cols-2 tw-gap-2">
            {prices.map((range) => (
              <Button
                key={range.label}
                className="tw-min-w-0 tw-px-2"
                style={{ fontSize: 12 }}
                aria-pressed={
                  draft.min === range.min && draft.max === range.max
                }
                type={
                  draft.min === range.min && draft.max === range.max
                    ? 'primary'
                    : 'default'
                }
                onClick={() =>
                  setDraft({ ...draft, min: range.min, max: range.max })
                }
              >
                {range.label}
              </Button>
            ))}
          </div>
          <div className="tw-grid tw-grid-cols-2 tw-gap-3">
            <label className="tw-min-w-0 tw-text-sm">
              Giá từ (đ)
              <InputNumber<number>
                aria-label="Giá từ (đ)"
                min={0}
                precision={0}
                controls={false}
                className="tw-mt-2 tw-w-full"
                suffix="đ"
                value={draft.min}
                formatter={(value) =>
                  value === undefined || value === null
                    ? ''
                    : money.format(Number(value))
                }
                parser={(value) => Number((value ?? '').replace(/\D/g, ''))}
                onChange={(value) => setDraft({ ...draft, min: value })}
              />
            </label>
            <label className="tw-min-w-0 tw-text-sm">
              Đến (đ)
              <InputNumber<number>
                aria-label="Đến (đ)"
                min={0}
                precision={0}
                controls={false}
                className="tw-mt-2 tw-w-full"
                suffix="đ"
                value={draft.max}
                formatter={(value) =>
                  value === undefined || value === null
                    ? ''
                    : money.format(Number(value))
                }
                parser={(value) => Number((value ?? '').replace(/\D/g, ''))}
                onChange={(value) => setDraft({ ...draft, max: value })}
              />
            </label>
          </div>
          {invalidRange && (
            <p
              role="alert"
              className="tw-mt-2 tw-text-sm tw-text-red-600"
            >
              Giá từ không được lớn hơn giá đến.
            </p>
          )}
        </section>
        <section className="tw-border-t tw-border-line tw-py-5">
          <h3>Tình trạng</h3>
          <Checkbox
            checked={draft.inStock}
            onChange={(event) =>
              setDraft({ ...draft, inStock: event.target.checked })
            }
          >
            Chỉ sách còn hàng
          </Checkbox>
        </section>
      </Drawer>
    </div>
  );
}
