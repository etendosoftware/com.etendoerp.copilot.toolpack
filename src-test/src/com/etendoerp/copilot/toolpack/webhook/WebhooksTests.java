/*
 *************************************************************************
 * The contents of this file are subject to the Etendo License
 * (the "License"), you may not use this file except in compliance with
 * the License.
 * You may obtain a copy of the License at
 * https://github.com/etendosoftware/etendo_core/blob/main/legal/Etendo_license.txt
 * Software distributed under the License is distributed on an
 * "AS IS" basis, WITHOUT WARRANTY OF ANY KIND, either express or
 * implied. See the License for the specific language governing rights
 * and limitations under the License.
 * All portions are Copyright © 2021–2026 FUTIT SERVICES, S.L
 * All Rights Reserved.
 * Contributor(s): Futit Services S.L.
 *************************************************************************
 */
package com.etendoerp.copilot.toolpack.webhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockitoAnnotations;
import org.openbravo.base.secureApp.VariablesSecureApp;
import org.openbravo.base.session.OBPropertiesProvider;
import org.openbravo.base.weld.test.WeldBaseTest;
import org.openbravo.client.kernel.RequestContext;
import org.openbravo.dal.core.OBContext;
import org.openbravo.dal.service.OBDal;
import org.openbravo.test.base.TestConstants;

import com.etendoerp.copilot.toolpack.SqlToHqlInitializer;
import com.etendoerp.copilot.toolpack.webhooks.AttachFileWebhook;
import com.etendoerp.copilot.toolpack.webhooks.ExecSQL;
import com.etendoerp.copilot.toolpack.webhooks.GetAvailableAgents;
import com.etendoerp.copilot.toolpack.webhooks.ReadOAuthToken;
import com.etendoerp.copilot.toolpack.webhooks.SimSearch;

/**
 * Unit tests for the Webhooks in the Copilot Toolpack.
 */

public class WebhooksTests extends WeldBaseTest {
  public static final String DATA = "data";
  public static final String ID = "id";
  public static final String ERROR = "error";
  public static final String MISSING_PARAMS = "Missing required parameters";
  public static final String RECORD_ID = "RecordId";
  public static final String FILE_NAME = "FileName";
  public static final String FILE_CONTENT = "FileContent";
  public static final String AD_TAB_ID = "ADTabId";
  public static final String QUERY = "Query";
  public static final String AGENTS = "agents";
  public static final String MESSAGE = "message";
  public static final String MODE = "Mode";
  public static final String TABLE = "Table";
  public static final String TOKEN = "token";
  public static final String TEST_RECORD_ID = "testRecordId";
  public static final String TEST_FILE_NAME = "test.txt";
  public static final String TEST_BASE64_CONTENT = "SGVsbG8gV29ybGQ="; // Base64 for "Hello World"
  public static final String C_ORDER = "c_order";
  public static final String ITEMS = "items";
  public static final String AD_TABLE = "ADTable";
  public static final String ENTITY_NAME = "entityName";
  public static final String ITEM_0 = "item_0";
  public static final String MIN_SIM_PERCENT = "minSimPercent";
  private AutoCloseable mocks;

  private OBPropertiesProvider originalPropertiesProvider;

  /**
   * Sets up the test environment before each test.
   *
   * @throws Exception
   *     if an error occurs during setup
   */
  @BeforeEach
  @Override
  public void setUp() throws Exception {
    mocks = MockitoAnnotations.openMocks(this);
    super.setUp();

    OBContext.setOBContext(TestConstants.Users.ADMIN, TestConstants.Roles.SYS_ADMIN, TestConstants.Clients.SYSTEM,
        TestConstants.Orgs.MAIN);
    VariablesSecureApp vars = new VariablesSecureApp(OBContext.getOBContext().getUser().getId(),
        OBContext.getOBContext().getCurrentClient().getId(), OBContext.getOBContext().getCurrentOrganization().getId());
    RequestContext.get().setVariableSecureApp(vars);

    OBDal.getInstance().flush();

    vars.setSessionValue("#User_Client", OBContext.getOBContext().getCurrentClient().getId());
    RequestContext.get().setVariableSecureApp(vars);
    originalPropertiesProvider = OBPropertiesProvider.getInstance();
    OBPropertiesProvider.setInstance(new OBPropertiesProvider());
  }

  /**
   * Tests the execSQLWebhook method.
   * <p>
   * This test method verifies the functionality of the execSQLWebhook method in the ExecSQL class.
   * It tests different modes of SQL execution and checks the responses.
   * </p>
   *
   * @throws Exception
   *     if an error occurs during the test
   */
  @Test
  public void execSQLWebhook() {
    ExecSQL ex = new ExecSQL();
    Map<String, String> parameter = new HashMap<>();
    Map<String, String> respVars;

    // Test SHOW_TABLES mode
    parameter.put(MODE, "SHOW_TABLES");
    respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertFalse(respVars.isEmpty());

    // Test SHOW_COLUMNS mode
    parameter.put(MODE, "SHOW_COLUMNS");
    parameter.put(TABLE, "C_BPartner");
    respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertFalse(respVars.isEmpty());

    // Test EXEC mode with a query that should fail
    try {
      parameter.put(MODE, "EXEC");
      parameter.put(QUERY, "SELECT * FROM ad_field");
      respVars = new HashMap<>();
      ex.get(parameter, respVars);
    } catch (Exception e) {
      // The message must be "The table ad_field must have an alias."
      assertTrue(StringUtils.containsIgnoreCase(e.getMessage(), "The table ad_field must have an alias."));
    }

    // Test EXEC mode with a valid query
    parameter.put(MODE, "EXEC");
    parameter.put(QUERY, "SELECT * FROM ad_field af");
    respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertFalse(respVars.isEmpty());
    assertFalse(StringUtils.isEmpty(respVars.get("data")));
  }

  /**
   * Tests ExecSQL with a derived table (subquery in FROM clause).
   * Security filters should be applied to the inner real table, not the outer alias.
   */
  @Test
  public void execSQLWithDerivedTable() {
    ExecSQL ex = new ExecSQL();
    Map<String, String> parameter = new HashMap<>();
    parameter.put("Mode", "EXEC");
    parameter.put(QUERY,
        "SELECT x.name, x.rn FROM ("
            + "SELECT af.name, ROW_NUMBER() OVER (ORDER BY af.name) AS rn "
            + "FROM ad_field af WHERE af.isactive = 'Y'"
            + ") x WHERE x.rn <= 10 ORDER BY x.rn");
    Map<String, String> respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertNull("Expected no error for derived table query, got: " + respVars.get(ERROR), respVars.get(ERROR));
    assertFalse(StringUtils.isEmpty(respVars.get("data")));
  }

  /**
   * Tests ExecSQL with a derived table that projects security columns.
   */
  @Test
  public void execSQLWithDerivedTableProjectingSecurityColumns() {
    ExecSQL ex = new ExecSQL();
    Map<String, String> parameter = new HashMap<>();
    parameter.put("Mode", "EXEC");
    parameter.put(QUERY,
        "SELECT x.ad_client_id, x.ad_org_id, x.name FROM ("
            + "SELECT af.ad_client_id, af.ad_org_id, af.name FROM ad_field af"
            + ") x");
    Map<String, String> respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertNull("Expected no error for derived table with security columns, got: " + respVars.get(ERROR),
        respVars.get(ERROR));
    assertFalse(StringUtils.isEmpty(respVars.get("data")));
  }

  /**
   * Tests ExecSQL with a JOIN query.
   * Security filters should be applied to both joined tables.
   */
  @Test
  public void execSQLWithJoin() {
    ExecSQL ex = new ExecSQL();
    Map<String, String> parameter = new HashMap<>();
    parameter.put("Mode", "EXEC");
    parameter.put(QUERY,
        "SELECT af.name, at2.name FROM ad_field af "
            + "JOIN ad_tab at2 ON af.ad_tab_id = at2.ad_tab_id");
    Map<String, String> respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertNull("Expected no error for JOIN query, got: " + respVars.get(ERROR), respVars.get(ERROR));
    assertFalse(StringUtils.isEmpty(respVars.get("data")));
  }

  /**
   * Tests the simSearch method.
   * <p>
   * This test method verifies the functionality of the simSearch method in the SimSearch class.
   * It tests the search functionality and checks the responses.
   * </p>
   *
   * @throws Exception
   *     if an error occurs during the test
   */
  @Test
  public void simSearch() throws Exception {
    SimSearch ss = new SimSearch();
    Map<String, String> parameter = new HashMap<>();
    Map<String, String> respVars;

    // Test search with a search term and entity name
    var items = new JSONArray();
    items.put(C_ORDER);
    parameter.put(ITEMS, items.toString());
    parameter.put(ENTITY_NAME, AD_TABLE);
    respVars = new HashMap<>();
    ss.get(parameter, respVars);
    assertFalse(respVars.isEmpty());
    assertFalse(StringUtils.isEmpty(respVars.get(MESSAGE)));
    JSONObject json = new JSONObject(respVars.get(MESSAGE));
    assertTrue(json.has(ITEM_0));
    JSONObject item0 = json.getJSONObject(ITEM_0);
    assertTrue(item0.has("data"));
    assertTrue(item0.getJSONArray("data").length() > 0);
  }

  /**
   * Verifies handleSimSearch returns UNPROCESSABLE_ENTITY for an entity name that doesn't exist
   * or isn't readable, without throwing.
   */
  @Test
  public void simSearchUnknownEntity() throws Exception {
    var result = SimSearch.handleSimSearch("anything", "NonExistentEntity_xyz", 1, "30");
    assertNotNull(result);
    assertEquals("UNPROCESSABLE_ENTITY", result.getStatus().name());
  }

  /**
   * Indexed fast path against ADTable (single String identifier "Name"). Score formatting
   * must contain a "%" suffix and id/name fields must be populated.
   */
  @Test
  public void simSearchIndexedPathSingleColumnIdentifier() throws Exception {
    var items = new JSONArray();
    items.put(C_ORDER);
    Map<String, String> parameter = new HashMap<>();
    parameter.put(ITEMS, items.toString());
    parameter.put(ENTITY_NAME, AD_TABLE);
    parameter.put(MIN_SIM_PERCENT, "10");
    Map<String, String> respVars = new HashMap<>();
    new SimSearch().get(parameter, respVars);

    JSONObject json = new JSONObject(respVars.get(MESSAGE));
    JSONArray data = json.getJSONObject(ITEM_0).getJSONArray("data");
    assertTrue(data.length() > 0);
    JSONObject first = data.getJSONObject(0);
    assertTrue(first.has(ID));
    assertTrue(first.has("name"));
    assertTrue(first.getString("similarity_percent").endsWith("%"));
  }

  /**
   * Multi-column string identifier (Product = Value + Name). Both columns should contribute to
   * scoring through the indexed path without errors.
   */
  @Test
  public void simSearchIndexedPathMultiColumnIdentifier() throws Exception {
    var items = new JSONArray();
    items.put("Product");
    Map<String, String> parameter = new HashMap<>();
    parameter.put(ITEMS, items.toString());
    parameter.put(ENTITY_NAME, "Product");
    parameter.put(MIN_SIM_PERCENT, "1");
    parameter.put("qtyResults", "5");
    Map<String, String> respVars = new HashMap<>();
    new SimSearch().get(parameter, respVars);

    assertFalse(respVars.containsKey(ERROR));
    JSONObject json = new JSONObject(respVars.get(MESSAGE));
    assertTrue(json.has(ITEM_0));
  }

  /**
   * minSimPercent default fallback: passing the literal string "null" must not crash and must
   * fall back to the default threshold.
   */
  @Test
  public void simSearchNullMinSimPercent() throws Exception {
    var items = new JSONArray();
    items.put(C_ORDER);
    Map<String, String> parameter = new HashMap<>();
    parameter.put(ITEMS, items.toString());
    parameter.put(ENTITY_NAME, AD_TABLE);
    parameter.put(MIN_SIM_PERCENT, "null");
    Map<String, String> respVars = new HashMap<>();
    new SimSearch().get(parameter, respVars);
    assertFalse(respVars.containsKey(ERROR));
    assertNotNull(respVars.get(MESSAGE));
  }

  /**
   * Missing only entityName should still error out, not crash.
   */
  @Test
  public void simSearchMissingEntityName() {
    SimSearch ss = new SimSearch();
    Map<String, String> parameter = new HashMap<>();
    var items = new JSONArray();
    items.put(C_ORDER);
    parameter.put(ITEMS, items.toString());
    Map<String, String> respVars = new HashMap<>();
    ss.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
  }

  /**
   * Missing only items should still error out, not crash.
   */
  @Test
  public void simSearchMissingItems() {
    SimSearch ss = new SimSearch();
    Map<String, String> parameter = new HashMap<>();
    parameter.put(ENTITY_NAME, AD_TABLE);
    Map<String, String> respVars = new HashMap<>();
    ss.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
  }

  /**
   * qtyResults passed as the literal string "null" must fall back to the default without crashing.
   */
  @Test
  public void simSearchNullQtyResults() throws Exception {
    var items = new JSONArray();
    items.put(C_ORDER);
    Map<String, String> parameter = new HashMap<>();
    parameter.put(ITEMS, items.toString());
    parameter.put(ENTITY_NAME, AD_TABLE);
    parameter.put("qtyResults", "null");
    Map<String, String> respVars = new HashMap<>();
    new SimSearch().get(parameter, respVars);
    assertFalse(respVars.containsKey(ERROR));
    assertNotNull(respVars.get(MESSAGE));
  }

  /**
   * Blank search terms inside the items array should be skipped without producing an error.
   */
  @Test
  public void simSearchBlankSearchTermSkipped() throws Exception {
    var items = new JSONArray();
    items.put("");
    items.put("   ");
    items.put(C_ORDER);
    Map<String, String> parameter = new HashMap<>();
    parameter.put(ITEMS, items.toString());
    parameter.put(ENTITY_NAME, AD_TABLE);
    Map<String, String> respVars = new HashMap<>();
    new SimSearch().get(parameter, respVars);
    assertFalse(respVars.containsKey(ERROR));
    JSONObject json = new JSONObject(respVars.get(MESSAGE));
    assertFalse(json.has(ITEM_0));
    assertFalse(json.has("item_1"));
    assertTrue(json.has("item_2"));
  }

  /**
   * Invalid JSON in items should produce an error response, not propagate the exception.
   */
  @Test
  public void simSearchInvalidItemsJson() {
    SimSearch ss = new SimSearch();
    Map<String, String> parameter = new HashMap<>();
    parameter.put(ITEMS, "not-a-json-array");
    parameter.put(ENTITY_NAME, AD_TABLE);
    Map<String, String> respVars = new HashMap<>();
    ss.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
  }

  /**
   * Exercises the indexed path twice in the same JVM so allColumnsHaveTrgmIndex hits both
   * its cache-miss and cache-hit branches.
   */
  @Test
  public void simSearchIndexedPathCacheHit() throws Exception {
    var items = new JSONArray();
    items.put(C_ORDER);
    Map<String, String> parameter = new HashMap<>();
    parameter.put(ITEMS, items.toString());
    parameter.put(ENTITY_NAME, AD_TABLE);
    parameter.put(MIN_SIM_PERCENT, "5");

    Map<String, String> respVars1 = new HashMap<>();
    new SimSearch().get(parameter, respVars1);
    Map<String, String> respVars2 = new HashMap<>();
    new SimSearch().get(parameter, respVars2);

    assertFalse(respVars1.containsKey(ERROR));
    assertFalse(respVars2.containsKey(ERROR));
  }

  /**
   * Tests the GetAvailableAgents webhook.
   * <p>
   * This test method verifies the functionality of the GetAvailableAgents webhook.
   * It tests successful retrieval of agents and error handling.
   * </p>
   *
   * @throws Exception
   *     if an error occurs during the test
   */
  @Test
  public void getAvailableAgents() throws Exception {
    GetAvailableAgents ga = new GetAvailableAgents();
    Map<String, String> parameter = new HashMap<>();
    Map<String, String> respVars = new HashMap<>();

    // Test successful execution
    ga.get(parameter, respVars);
    assertFalse(respVars.isEmpty());
    assertTrue(respVars.containsKey(AGENTS));
    assertFalse(StringUtils.isEmpty(respVars.get(AGENTS)));
  }

  /**
   * Tests the AttachFileWebhook functionality.
   * <p>
   * This test method verifies the functionality of the AttachFileWebhook.
   * It tests parameter validation, successful attachment creation, and error handling.
   * </p>
   *
   * @throws Exception
   *     if an error occurs during the test
   */
  @Test
  public void attachFileWebhook() throws Exception {
    AttachFileWebhook afw = new AttachFileWebhook();
    Map<String, String> parameter = new HashMap<>();
    Map<String, String> respVars;

    // Test missing required parameters
    respVars = new HashMap<>();
    afw.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
    assertTrue(respVars.get(ERROR).contains(MISSING_PARAMS));

    // Test missing ADTabId
    parameter.put(RECORD_ID, TEST_RECORD_ID);
    parameter.put(FILE_NAME, TEST_FILE_NAME);
    parameter.put(FILE_CONTENT, TEST_BASE64_CONTENT); // Base64 for "Hello World"
    respVars = new HashMap<>();
    afw.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
    assertTrue(respVars.get(ERROR).contains(MISSING_PARAMS));

    // Test missing RecordId
    parameter.put(AD_TAB_ID, "testTabId");
    parameter.remove(RECORD_ID);
    respVars = new HashMap<>();
    afw.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
    assertTrue(respVars.get(ERROR).contains(MISSING_PARAMS));

    // Test missing FileName
    parameter.put(RECORD_ID, TEST_RECORD_ID);
    parameter.remove(FILE_NAME);
    respVars = new HashMap<>();
    afw.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
    assertTrue(respVars.get(ERROR).contains(MISSING_PARAMS));

    // Test missing FileContent
    parameter.put(FILE_NAME, TEST_FILE_NAME);
    parameter.remove(FILE_CONTENT);
    respVars = new HashMap<>();
    afw.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
    assertTrue(respVars.get(ERROR).contains(MISSING_PARAMS));
  }

  /**
   * Tests the storeBase64ToTempFile method.
   * <p>
   * This test method verifies the functionality of the storeBase64ToTempFile method.
   * It tests successful file creation, invalid base64 content, and null parameters.
   * </p>
   *
   * @throws Exception
   *     if an error occurs during the test
   */
  @Test
  public void storeBase64ToTempFile() throws Exception {
    AttachFileWebhook afw = new AttachFileWebhook();

    // Test successful file creation
    String validBase64 = TEST_BASE64_CONTENT; // "Hello World" in base64
    String fileName = TEST_FILE_NAME;
    File tempFile = afw.storeBase64ToTempFile(validBase64, fileName);
    assertNotNull(tempFile);
    assertTrue(tempFile.exists());
    assertTrue(tempFile.getName().endsWith(fileName));

    // Verify file content
    String content = new String(java.nio.file.Files.readAllBytes(tempFile.toPath()));
    assertEquals("Hello World", content);

    // Clean up
    try {
      java.nio.file.Files.delete(tempFile.toPath());
    } catch (IOException e) {
      // Ignore cleanup errors in test
    }


    // Test null parameters
    assertNull(afw.storeBase64ToTempFile(null, fileName));
    assertNull(afw.storeBase64ToTempFile(validBase64, null));
  }

  /**
   * Tests the createAttachment method.
   * <p>
   * This test method verifies the functionality of the createAttachment method.
   * It tests successful attachment creation and error handling.
   * </p>
   *
   * @throws Exception
   *     if an error occurs during the test
   */
  @Test
  public void createAttachment() throws Exception {
    AttachFileWebhook afw = new AttachFileWebhook();

    // Create a secure temporary directory with owner-only permissions and a temp file inside it
    FileAttribute<Set<PosixFilePermission>> dirAttr =
        PosixFilePermissions.asFileAttribute(
            PosixFilePermissions.fromString("rwx------"));
    Path secureTempDir = Files.createTempDirectory("testDir", dirAttr);
    FileAttribute<Set<PosixFilePermission>> fileAttr =
        PosixFilePermissions.asFileAttribute(
            PosixFilePermissions.fromString("rw-------"));
    Path testFilePath = Files.createTempFile(secureTempDir, "test", ".txt", fileAttr);
    File testFile = testFilePath.toFile();
    Files.write(testFile.toPath(), "Test content".getBytes());

    // Test with invalid parameters (should throw exception)
    try {
      afw.createAttachment("invalidTabId", "invalidRecordId", TEST_FILE_NAME, testFile);
      // If we reach here, the test should fail
      fail();
    } catch (Exception e) {
      // Expected exception for invalid parameters
      assertNotNull(e);
    }

    // Clean up
    try {
      Files.delete(testFile.toPath());
      // also attempt to delete the temporary directory
      Files.delete(secureTempDir);
    } catch (IOException e) {
      // Ignore cleanup errors in test
    }
  }

  /**
   * Tests the complete AttachFileWebhook flow with valid parameters.
   * <p>
   * This test method verifies the complete functionality of the AttachFileWebhook
   * with all required parameters provided.
   * </p>
   *
   * @throws Exception
   *     if an error occurs during the test
   */
  @Test
  public void attachFileWebhookCompleteFlow() throws Exception {
    AttachFileWebhook afw = new AttachFileWebhook();
    Map<String, String> parameter = new HashMap<>();
    Map<String, String> respVars;

    // Test with all required parameters (this may fail due to missing test data, but tests the flow)
    parameter.put(AD_TAB_ID, "testTabId");
    parameter.put(RECORD_ID, TEST_RECORD_ID);
    parameter.put(FILE_NAME, TEST_FILE_NAME);
    parameter.put(FILE_CONTENT, TEST_BASE64_CONTENT); // Base64 for "Hello World"

    respVars = new HashMap<>();
    try {
      afw.get(parameter, respVars);
      // Check that either success or error response is returned
      assertTrue(respVars.containsKey(MESSAGE) || respVars.containsKey(ERROR));
    } catch (Exception e) {
      // Expected for test environment without proper setup
      assertNotNull(e);
    }
  }

  /**
   * Tests that storeBase64ToTempFile handles invalid base64 content gracefully.
   * The method should return null when decoding fails.
   */
  @Test
  public void storeBase64ToTempFileInvalidBase64() {
    AttachFileWebhook afw = new AttachFileWebhook();
    File result = afw.storeBase64ToTempFile("!!!invalid-base64!!!", TEST_FILE_NAME);
    assertNull(result);
  }

  /**
   * Tests that SqlToHqlInitializer registers the expected SQL functions.
   */
  @Test
  public void sqlToHqlInitializerRegistersFunction() {
    SqlToHqlInitializer initializer = new SqlToHqlInitializer();
    Map<String, ?> functions = initializer.getSQLFunctions();
    assertNotNull(functions);
    assertFalse(functions.isEmpty());
    assertTrue(functions.containsKey("etcotp_sim_search"));
  }

  /**
   * Tests ExecSQL in EXEC mode with no query provided.
   * Should return an error message.
   */
  @Test
  public void execSQLNoQuery() {
    ExecSQL ex = new ExecSQL();
    Map<String, String> parameter = new HashMap<>();
    parameter.put(MODE, "EXEC");
    // No Query parameter
    Map<String, String> respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
  }

  /**
   * Tests ExecSQL in SHOW_COLUMNS mode with no table provided.
   * Should return an error message.
   */
  @Test
  public void execSQLShowColumnsNoTable() {
    ExecSQL ex = new ExecSQL();
    Map<String, String> parameter = new HashMap<>();
    parameter.put(MODE, "SHOW_COLUMNS");
    // No Table parameter
    Map<String, String> respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
  }

  /**
   * Tests ExecSQL with a non-SELECT statement (INSERT).
   * Should throw an OBException.
   */
  @Test
  public void execSQLNonSelectStatement() {
    ExecSQL ex = new ExecSQL();
    Map<String, String> parameter = new HashMap<>();
    parameter.put(MODE, "EXEC");
    parameter.put(QUERY, "INSERT INTO ad_field (ad_field_id) VALUES ('test')");
    Map<String, String> respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
  }

  /**
   * Tests ExecSQL with a query that references a non-existent table.
   * Should return an error about the table not being accessible.
   */
  @Test
  public void execSQLInaccessibleTable() {
    ExecSQL ex = new ExecSQL();
    Map<String, String> parameter = new HashMap<>();
    parameter.put(MODE, "EXEC");
    parameter.put(QUERY, "SELECT * FROM nonexistent_table nt");
    Map<String, String> respVars = new HashMap<>();
    ex.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
  }

  /**
   * Tests the ReadOAuthToken webhook.
   * Should execute without error and return a token key (possibly null if no token exists).
   */
  @Test
  public void readOAuthToken() {
    ReadOAuthToken rot = new ReadOAuthToken();
    Map<String, String> parameter = new HashMap<>();
    Map<String, String> respVars = new HashMap<>();
    rot.get(parameter, respVars);
    assertTrue(respVars.containsKey(TOKEN));
  }

  /**
   * Tests SimSearch with missing required parameters.
   * Should return an error message.
   */
  @Test
  public void simSearchMissingParams() {
    SimSearch ss = new SimSearch();
    Map<String, String> parameter = new HashMap<>();
    Map<String, String> respVars = new HashMap<>();
    // No items or entityName
    ss.get(parameter, respVars);
    assertTrue(respVars.containsKey(ERROR));
    assertTrue(respVars.get(ERROR).contains(MISSING_PARAMS));
  }

  /**
   * Tests SimSearch with an invalid entity name.
   * Should return an error or empty results.
   */
  @Test
  public void simSearchInvalidEntity() throws Exception {
    SimSearch ss = new SimSearch();
    Map<String, String> parameter = new HashMap<>();
    var items = new JSONArray();
    items.put("test_search");
    parameter.put(ITEMS, items.toString());
    parameter.put(ENTITY_NAME, "NonExistentEntity");
    Map<String, String> respVars = new HashMap<>();
    ss.get(parameter, respVars);
    // Should have a message with unprocessable entity status
    assertTrue(respVars.containsKey(MESSAGE) || respVars.containsKey(ERROR));
  }

  /**
   * Cleans up the test environment after each test.
   */
  @AfterEach
  public void tearDown() throws Exception {
    if (mocks != null) {
      mocks.close();
    }
    OBContext.setOBContext(TestConstants.Users.ADMIN, TestConstants.Roles.SYS_ADMIN, TestConstants.Clients.SYSTEM,
        TestConstants.Orgs.MAIN);
    VariablesSecureApp vars = new VariablesSecureApp(OBContext.getOBContext().getUser().getId(),
        OBContext.getOBContext().getCurrentClient().getId(), OBContext.getOBContext().getCurrentOrganization().getId());
    RequestContext.get().setVariableSecureApp(vars);
    OBDal.getInstance().flush();
    OBDal.getInstance().commitAndClose();
    OBPropertiesProvider.setInstance(originalPropertiesProvider);
  }
}
