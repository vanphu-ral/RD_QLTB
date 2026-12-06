export const MACHINE_TYPE_OPTIONS: { label: string; value: string }[] = Array.from(
  { length: 18 },
  (_, i) => {
    const value = `Type ${i + 1}`;
    return { label: value, value };
  }
);
