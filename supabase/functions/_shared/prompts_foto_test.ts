import { promptFoto } from "./prompts_foto.ts";

Deno.test("mejorar conserva mangas largas, infiere cortes y no plancha la tela", () => {
  const prompt = promptFoto("mejorar");
  if (
    !prompt.includes("full-length sleeves") ||
    !prompt.includes("reconstruct a complete")
  ) {
    throw new Error(
      "Mejorar debe conservar mangas largas y completar partes cortadas.",
    );
  }
  if (
    !prompt.includes("do not iron, smooth") || !prompt.includes("exact hue")
  ) {
    throw new Error("Mejorar debe preservar color y textura sin planchar.");
  }
});

Deno.test("planchar elimina arrugas sin cambiar la prenda ni su tipo de manga", () => {
  const prompt = promptFoto("planchar");
  if (
    !prompt.includes("full-length sleeves") ||
    !prompt.includes("Smooth wrinkles")
  ) {
    throw new Error("Planchar debe conservar mangas y quitar arrugas.");
  }
  if (
    !prompt.includes("Preserve its exact hue") ||
    !prompt.includes("Keep the garment")
  ) {
    throw new Error("Planchar debe preservar color y silueta.");
  }
});
