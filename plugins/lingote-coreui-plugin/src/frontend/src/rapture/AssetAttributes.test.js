/*
 * Sonatype Nexus (TM) Open Source Version
 * Copyright (c) 2008-present Sonatype, Inc.
 * All rights reserved. Includes the third-party code listed at http://links.sonatype.com/products/nexus/oss/attributions.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 *
 * Sonatype Nexus (TM) Professional Version is available from Sonatype, Inc. "Sonatype" and "Sonatype Nexus" are trademarks
 * of Sonatype, Inc. Apache Maven is a trademark of the Apache Software Foundation. M2eclipse is a trademark of the
 * Eclipse Foundation. All other trademarks are the property of their respective owners.
 */

/*
 * Regression test for the label column renderer of NX.coreui.view.component.AssetAttributes.
 * Loads the real ExtJS source with a minimal Ext stub (Ext JS is not available to Jest).
 */
const fs = require('fs');
const path = require('path');

const SOURCE = path.resolve(__dirname,
    '../../../main/resources/static/rapture/NX/coreui/view/component/AssetAttributes.js');

// Mirrors Ext.String.htmlEncode semantics (& < > " ' -> entities).
const htmlEncode = (v) => String(v).replace(/[&<>"']/g, (c) =>
    ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));

function loadLabelRenderer() {
  let config;
  const Ext = {
    define: (name, cfg) => { config = cfg; },
    create: () => ({}),
    String: {htmlEncode},
    htmlEncode
  };
  new Function('Ext', 'NX', fs.readFileSync(SOURCE, 'utf8'))(Ext, {});
  return config.columns.items.find((c) => c.dataIndex === 'label').renderer;
}

describe('AssetAttributes label renderer', () => {
  const key = '"><img src=x onerror=alert(1)>\'<b>k&ey</b>';

  it('renders an untrusted attribute key as text in the cell and tooltip', () => {
    const metaData = {};
    const cell = loadLabelRenderer()(key, metaData);

    const td = document.createElement('div');
    td.innerHTML = '<table><tr><td ' + metaData.tdAttr + '>' + cell + '</td></tr></table>';
    const cellEl = td.querySelector('td');

    // no injected elements or extra attributes
    expect(td.querySelector('img, b')).toBeNull();
    expect(cellEl.getAttributeNames()).toEqual(['data-qtip']);
    // cell shows the literal key
    expect(cellEl.textContent).toBe(key);
    // tooltip content is rendered as HTML by Ext QuickTips, so it must still be encoded after attribute decoding
    const tip = document.createElement('div');
    tip.innerHTML = cellEl.getAttribute('data-qtip');
    expect(tip.children.length).toBe(0);
    expect(tip.textContent).toBe(key);
  });

  it('leaves plain keys readable', () => {
    const metaData = {};
    expect(loadLabelRenderer()('size', metaData)).toBe('size');
    expect(metaData.tdAttr).toBe('data-qtip="size"');
  });
});
