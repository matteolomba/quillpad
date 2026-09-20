package org.qosp.notes.ui.ds

/**
 * Token del design system Miele, single source documentata.
 *
 * Curvature (Shape.Miele in `themes.xml`, nessun glow):
 * pill (componenti piccoli) / 20dp (card, righe attive) / 28dp (dialoghi).
 * I drawable grezzi riusano gli stessi raggi via `R.dimen.ds_radius_*`
 * (`dock_background`, `dock_item_active`, `background_ds_card`,
 * `background_edit_text` per gli input, header drawer).
 *
 * Righe impostazioni: 60dp con tile 40dp (`layout_about_item`,
 * `R.dimen.ds_row_min_height` / `ds_tile_size`), ripple primario.
 *
 * Colori: ruoli M3 `?attr/colorPrimary` (sezioni e stati attivi),
 * `colorOnPrimary` su primario, `colorOnSurfaceVariant` per stati inattivi.
 * I titoli di sezione usano sempre Jakarta Bold + `colorPrimary`,
 * mai override per-componente del font.
 *
 * Type: Jakarta di default dal tema (titoli/header), Inter per il corpo.
 */
object Ds
