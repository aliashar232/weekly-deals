import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { validateCatalog } from "../../scripts/seedCatalog";

it("ships six categories with twelve unique real-image products each and explicit sample percentages", () => {
  const products = validateCatalog(JSON.parse(readFileSync(resolve(__dirname, "../../scripts/catalog.json"), "utf8")));
  expect(products).toHaveLength(72);
  expect(new Set(products.map(product => product.asin)).size).toBe(72);
  const categories = new Map<string, number>();
  for (const product of products) {
    categories.set(product.category, (categories.get(product.category) ?? 0) + 1);
    expect(product.imageUrl).toMatch(/^https:\/\/m\.media-amazon\.com\/images\/I\//);
    expect(product.sampleDiscountPercent).toBeGreaterThanOrEqual(5);
    expect(product.sampleDiscountPercent).toBeLessThanOrEqual(80);
  }
  expect(categories.size).toBe(6);
  expect([...categories.values()]).toEqual([12, 12, 12, 12, 12, 12]);
});

it("rejects untrusted image hosts and impossible or non-integer sample discounts", () => {
  const base = { asin: "B0BS1QCFHX", name: "Headphones", unit: "", category: "Electronics", description: "" };
  expect(() => validateCatalog([{ ...base, imageUrl: "https://example.test/image.jpg" }])).toThrow("imageUrl");
  expect(() => validateCatalog([{ ...base, imageUrl: "https://m.media-amazon.com.evil.test/images/I/x.jpg" }])).toThrow("imageUrl");
  for (const sampleDiscountPercent of [-1, 100, 10.5]) {
    expect(() => validateCatalog([{ ...base, sampleDiscountPercent }])).toThrow("sampleDiscountPercent");
  }
});
