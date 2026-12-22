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
 * Regression test: the blob store column of NX.coreui.view.repository.RepositoryListTemplate must render
 * blob store names (user-controlled, stored server-side) as text. Loads the real ExtJS source with a minimal stub.
 */
const fs = require('fs');
const path = require('path');

const SOURCE = path.resolve(__dirname,
    '../../../main/resources/static/rapture/NX/coreui/view/repository/RepositoryListTemplate.js');

// Mirrors Ext.String.htmlEncode semantics (& < > " ' -> entities).
const htmlEncode = (v) => String(v).replace(/[&<>"']/g, (c) =>
    ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));

function loadBlobStoreColumn() {
  let config;
  const Ext = {
    define: (name, cfg) => { config = cfg; },
    XTemplate: function() {},
    htmlEncode,
    String: {htmlEncode},
    util: {Format: {fileSize: (v) => v}}
  };
  const NX = {I18n: {get: (k) => k}};
  new Function('Ext', 'NX', fs.readFileSync(SOURCE, 'utf8'))(Ext, NX);
  const grid = Object.assign({callParent: () => {}}, config);
  grid.initComponent();
  return grid.columns.find((c) => c.dataIndex === 'blobStoreName');
}

// Ext grid columns without a renderer insert the raw value into the cell markup.
const renderCell = (column, value) => (column.renderer ? column.renderer(value) : value);

describe('RepositoryListTemplate blob store column', () => {
  const name = '"><img src=x onerror=alert(1)>\'<b>bl&ob</b>';

  it('renders a malicious blob store name as text', () => {
    const cell = document.createElement('div');
    cell.innerHTML = renderCell(loadBlobStoreColumn(), name);

    expect(cell.querySelector('img, b')).toBeNull();
    expect(cell.textContent).toBe(name);
  });

  it('leaves plain blob store names readable', () => {
    expect(renderCell(loadBlobStoreColumn(), 'default')).toBe('default');
  });
});
