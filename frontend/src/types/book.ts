export interface Book {
  id: number;
  title: string;
  subtitle: string;
  author: string;
  category: string;
  price: number;
  originalPrice: number;
  color: string;
  accent: string;
  stock: number;
  rating: string;
  reviewCount: number;
  tag: string;
  coverUrl?: string;
}
