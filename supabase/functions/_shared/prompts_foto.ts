export type ModoEdicionFoto = "mejorar" | "planchar";

const BASE =
  `Edit the clothing item in the input photo. Before editing, inspect and identify the garment type,
its sleeve length, neckline, cuffs, hem, construction, fabric, pattern and visible details.
The source photo is the authority for the garment's color and design. Preserve its exact hue, shade,
saturation, pattern, texture, material, logos, text, buttons, zippers, pockets and seams. Do not recolor,
color-correct, white-balance, brighten, darken, desaturate, redesign or invent visible details.
Keep the garment's true silhouette and proportions. A sweater, sweatshirt, hoodie, jacket or other
long-sleeved garment must keep full-length sleeves ending at the cuffs; never turn it into a short-sleeved
shirt. Preserve the observed sleeve length for every garment.
If the garment is partly outside the frame or occluded, infer only the most likely continuation from its
visible construction, and reconstruct a complete, plausible garment instead of cropping it or refusing
to edit. Be conservative where details are uncertain; do not invent logos, prints or decorative details.
Remove the background, person, hanger, hands and unrelated objects. Use a solid warm off-white background
(#F4F1EC), soft natural shadow, front-facing product view, centered garment, 3:4 portrait composition.
Return only the edited image.`;

export function promptFoto(modo: ModoEdicionFoto): string {
  if (modo === "mejorar") {
    return `${BASE}
Create a clean catalog photo of the same garment. Improve its isolation and presentation, but preserve
natural fabric texture and folds; do not iron, smooth, reshape or change the garment. Keep the whole
garment inside the frame with comfortable margins.`;
  }

  return `${BASE}
Make this same garment look freshly steamed and neatly arranged. Smooth wrinkles and temporary creases
without flattening permanent construction details, changing the fabric texture, or altering the garment's
shape. Arrange it naturally and symmetrically, keeping the correct sleeve length, cuffs, neckline and hem.
Use soft, even studio lighting that does not alter the garment's original colors.`;
}
