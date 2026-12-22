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
package org.sonatype.nexus.internal.email;

import org.apache.commons.mail.EmailConstants;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.capability.CapabilityRegistry;
import org.sonatype.nexus.common.event.EventManager;
import org.sonatype.nexus.crypto.secrets.Secret;
import org.sonatype.nexus.crypto.secrets.SecretsService;
import org.sonatype.nexus.email.EmailConfiguration;
import org.sonatype.nexus.security.UserIdHelper;
import org.sonatype.nexus.ssl.TrustStore;

import org.apache.commons.mail.Email;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.SimpleEmail;
import org.mockito.MockedStatic;

import javax.inject.Provider;
import javax.net.ssl.SSLContext;
import java.util.function.Function;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.*;
import static org.sonatype.nexus.internal.email.EmailManagerImpl.EMAIL_CONFIGURATION_SOURCE;

public class EmailManagerImplTest
    extends TestSupport
{
  private static final String PASSWORD_PLACEHOLDER = "#~NXRM~PLACEHOLDER~PASSWORD~#";

  @Mock
  private EventManager eventManager;

  @Mock
  private EmailConfigurationStore emailConfigurationStore;

  @Mock
  private TrustStore trustStore;

  @Mock
  private Function<EmailConfiguration, EmailConfiguration> defaults;

  @Mock
  private Provider capabilityRegistryProvider;

  @Mock
  private SecretsService secretsService;

  @InjectMocks
  private EmailManagerImpl emailManager;

  private MockedStatic<UserIdHelper> userIdHelperMock;

  @Before
  public void setup() {
    userIdHelperMock = mockStatic(UserIdHelper.class);
    userIdHelperMock.when(UserIdHelper::get).thenReturn("userId");
  }

  @After
  public void tearDown() {
    userIdHelperMock.close();
  }

  @Test
  public void testConfiguresEmailsCorrectly() throws Exception {
    when(trustStore.getSSLContext()).thenReturn(SSLContext.getDefault());

    EmailConfiguration emailConfig = mock(EmailConfiguration.class);
    when(emailConfig.getHost()).thenReturn("example.com");
    when(emailConfig.getPort()).thenReturn(25);
    when(emailConfig.getFromAddress()).thenReturn("sender@example.com");
    when(emailConfig.getUsername()).thenReturn("user");
    when(emailConfig.isStartTlsEnabled()).thenReturn(true);
    when(emailConfig.isStartTlsRequired()).thenReturn(false);
    when(emailConfig.isSslOnConnectEnabled()).thenReturn(false);
    when(emailConfig.isSslCheckServerIdentityEnabled()).thenReturn(false);
    when(emailConfig.isNexusTrustStoreEnabled()).thenReturn(true);

    SimpleEmail mail = spy(SimpleEmail.class);

    Email email = emailManager.apply(emailConfig, mail, "pass");

    assertThat(email.isStartTLSEnabled(), is(true));
    assertThat(email.isStartTLSRequired(), is(false));
    assertThat(email.isSSLOnConnect(), is(false));
    assertThat(email.isSSLCheckServerIdentity(), is(false));
    assertThat(email.getMailSession().getProperties().containsKey("mail.smtp.ssl.socketFactory"), is(true));
    assertThat(email.getMailSession().getProperties().containsKey(EmailConstants.MAIL_SMTP_SSL_ENABLE), is(true));
    assertThat(email.getMailSession().getProperties().containsKey("mail.smtp.socketFactory.class"), is(false));
    verify(mail).setAuthentication("user", "pass");
  }

  @Test
  public void testSetConfiguration() {
    EmailConfiguration oldEmailConfig = mock(EmailConfiguration.class);
    when(emailConfigurationStore.load()).thenReturn(oldEmailConfig);
    when(oldEmailConfig.copy()).thenReturn(oldEmailConfig);
    Secret oldPass = mock(Secret.class);
    when(oldEmailConfig.getPassword()).thenReturn(oldPass);
    EmailConfiguration emailConfig = mock(EmailConfiguration.class);
    Secret secret = mock(Secret.class);
    when(emailConfig.copy()).thenReturn(emailConfig);
    when(secretsService.encrypt(anyString(), any(), anyString())).thenReturn(secret);

    emailManager.setConfiguration(emailConfig, "newPassword");

    verify(emailConfigurationStore).save(emailConfig);
    verify(secretsService).encrypt(EMAIL_CONFIGURATION_SOURCE, "newPassword".toCharArray(), "userId");
    verify(secretsService).remove(oldPass);
    verify(eventManager).post(any());
  }

  @Test
  public void testSetConfigurationWithEmptyPassword() {
    EmailConfiguration oldEmailConfig = mock(EmailConfiguration.class);
    when(emailConfigurationStore.load()).thenReturn(oldEmailConfig);
    when(oldEmailConfig.copy()).thenReturn(oldEmailConfig);
    Secret oldPass = mock(Secret.class);
    when(oldEmailConfig.getPassword()).thenReturn(oldPass);
    EmailConfiguration emailConfig = mock(EmailConfiguration.class);
    Secret secret = mock(Secret.class);
    when(emailConfig.copy()).thenReturn(emailConfig);
    when(secretsService.encrypt(anyString(), any(), anyString())).thenReturn(secret);

    emailManager.setConfiguration(emailConfig, "");

    verify(emailConfigurationStore).save(emailConfig);
    verify(secretsService, never()).encrypt(anyString(), any(), anyString());
    verify(secretsService).remove(oldPass);
    verify(eventManager).post(any());
  }

  @Test
  public void testSetConfigurationWithException() {
    EmailConfiguration oldEmailConfig = mock(EmailConfiguration.class);
    when(emailConfigurationStore.load()).thenReturn(oldEmailConfig);
    when(oldEmailConfig.copy()).thenReturn(oldEmailConfig);
    Secret oldPass = mock(Secret.class);
    EmailConfiguration emailConfig = mock(EmailConfiguration.class);
    Secret secret = mock(Secret.class);
    when(emailConfig.copy()).thenReturn(emailConfig);
    when(secretsService.encrypt(anyString(), any(), anyString())).thenReturn(secret);
    when(emailConfig.getPassword()).thenReturn(secret);
    doThrow(new RuntimeException()).when(emailConfigurationStore).save(emailConfig);

    assertThrows(RuntimeException.class, () -> emailManager.setConfiguration(emailConfig, "newPassword"));

    verify(secretsService).encrypt(EMAIL_CONFIGURATION_SOURCE, "newPassword".toCharArray(), "userId");
    verify(secretsService).remove(secret);
    verify(secretsService, never()).remove(oldPass);
  }

  @Test
  public void testSetConfigurationWithPlaceHolder() {
    EmailConfiguration oldEmailConfig = mock(EmailConfiguration.class);
    when(emailConfigurationStore.load()).thenReturn(oldEmailConfig);
    when(oldEmailConfig.copy()).thenReturn(oldEmailConfig);
    Secret oldPass = mock(Secret.class);
    when(oldEmailConfig.getPassword()).thenReturn(oldPass);
    EmailConfiguration emailConfig = mock(EmailConfiguration.class);
    when(emailConfig.copy()).thenReturn(emailConfig);
    when(emailConfig.getPassword()).thenReturn(oldPass);

    emailManager.setConfiguration(emailConfig, PASSWORD_PLACEHOLDER);

    verify(emailConfigurationStore).save(emailConfig);
    verify(secretsService, never()).encrypt(EMAIL_CONFIGURATION_SOURCE, PASSWORD_PLACEHOLDER.toCharArray(), "userId");
    verify(secretsService, never()).remove(oldPass);
    verify(eventManager).post(any());
  }

  @Test
  public void testSendWithEnabledConfiguration() throws Exception {
    EmailConfiguration emailConfig = mock(EmailConfiguration.class);
    when(emailConfig.isEnabled()).thenReturn(true);
    when(emailConfigurationStore.load()).thenReturn(emailConfig);
    when(trustStore.getSSLContext()).thenReturn(SSLContext.getDefault());

    Email email = mock(Email.class);

    emailManager.send(email);

    verify(email).send();
  }

  @Test
  public void testSendWithDisabledConfiguration() throws Exception {
    EmailConfiguration emailConfig = mock(EmailConfiguration.class);
    when(emailConfig.isEnabled()).thenReturn(false);
    when(emailConfigurationStore.load()).thenReturn(emailConfig);

    Email email = mock(Email.class);

    emailManager.send(email);

    verify(email, never()).send();
  }

  @Test
  public void testOnStoreChanged() {
    EmailConfigurationData newConfig = new EmailConfigurationData();
    newConfig.setEnabled(true);
    newConfig.setHost("smtp.example.com");
    newConfig.setPort(587);
    newConfig.setUsername("user@example.com");
    Secret password = mock(Secret.class);
    newConfig.setPassword(password);
    newConfig.setFromAddress("noreply@example.com");
    newConfig.setSubjectPrefix("[Test]");
    newConfig.setStartTlsEnabled(true);
    newConfig.setStartTlsRequired(false);
    newConfig.setSslOnConnectEnabled(true);
    newConfig.setSslCheckServerIdentityEnabled(true);
    newConfig.setNexusTrustStoreEnabled(false);

    when(emailConfigurationStore.load()).thenReturn(newConfig);

    EmailConfigurationChanged event = new EmailConfigurationChanged();
    event.setRemoteNodeId("remoteNodeId");
    emailManager.onStoreChanged(event);

    EmailConfiguration retrievedConfig = emailManager.getConfiguration();

    assertThat(retrievedConfig.isEnabled(), is(true));
    assertThat(retrievedConfig.getHost(), is("smtp.example.com"));
    assertThat(retrievedConfig.getPort(), is(587));
    assertThat(retrievedConfig.getUsername(), is("user@example.com"));
    assertThat(retrievedConfig.getPassword(), is(password));
    assertThat(retrievedConfig.getFromAddress(), is("noreply@example.com"));
    assertThat(retrievedConfig.getSubjectPrefix(), is("[Test]"));
    assertThat(retrievedConfig.isStartTlsEnabled(), is(true));
    assertThat(retrievedConfig.isStartTlsRequired(), is(false));
    assertThat(retrievedConfig.isSslOnConnectEnabled(), is(true));
    assertThat(retrievedConfig.isSslCheckServerIdentityEnabled(), is(true));
    assertThat(retrievedConfig.isNexusTrustStoreEnabled(), is(false));
  }

  private EmailConfigurationData smtpConfig(final String host, final int port) {
    EmailConfigurationData config = new EmailConfigurationData();
    config.setEnabled(true);
    config.setHost(host);
    config.setPort(port);
    config.setFromAddress("noreply@example.com");
    return config;
  }

  private void storeSmtpConfig(final String host, final int port) {
    CapabilityRegistry registry = mock(CapabilityRegistry.class);
    when(capabilityRegistryProvider.get()).thenReturn(registry);
    EmailConfigurationData stored = smtpConfig(host, port);
    when(emailConfigurationStore.load()).thenReturn(stored);
  }

  @Test
  public void testSendVerificationRejectsUnconfiguredHost() {
    storeSmtpConfig("127.0.0.1", 1);

    EmailException e = assertThrows(EmailException.class,
        () -> emailManager.sendVerification(smtpConfig("169.254.169.254", 80), PASSWORD_PLACEHOLDER, "a@example.com"));
    assertThat(e.getMessage(), containsString("configured SMTP server"));
  }

  @Test
  public void testSendVerificationRejectsUnconfiguredPort() {
    storeSmtpConfig("127.0.0.1", 1);

    EmailException e = assertThrows(EmailException.class,
        () -> emailManager.sendVerification(smtpConfig("127.0.0.1", 6379), "pw", "a@example.com"));
    assertThat(e.getMessage(), containsString("configured SMTP server"));
  }

  @Test
  public void testSendVerificationAllowsConfiguredServer() {
    storeSmtpConfig("127.0.0.1", 1);

    // reaches the (unreachable) configured server: fails on connect, not on the destination guard
    EmailException e = assertThrows(EmailException.class,
        () -> emailManager.sendVerification(smtpConfig("127.0.0.1", 1), "a@example.com"));
    assertThat(e.getMessage(), not(containsString("configured SMTP server")));
  }

  /**
   * An operator with nexus:settings:update can save any host, verify, then restore the old settings.
   * The verification result must not reveal what the remote endpoint answered (banner/port oracle).
   */
  @Test
  public void testSendVerificationFailureDoesNotLeakRemoteResponse() throws Exception {
    try (java.net.ServerSocket server = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
      Thread t = new Thread(() -> {
        try (java.net.Socket s = server.accept()) {
          s.getOutputStream().write("HTTP/1.1 400 SECRET-INTERNAL-BANNER\r\n\r\n".getBytes("US-ASCII"));
          s.getOutputStream().flush();
          Thread.sleep(500);
        }
        catch (Exception ignore) {
          // test peer
        }
      });
      t.setDaemon(true);
      t.start();
      int port = server.getLocalPort();
      storeSmtpConfig("127.0.0.1", port);

      EmailException banner = assertThrows(EmailException.class,
          () -> emailManager.sendVerification(smtpConfig("127.0.0.1", port), "a@example.com"));
      assertSanitized(banner, port);

      storeRefusedAndAssertSameMessage(banner.getMessage());
    }
  }

  private void storeRefusedAndAssertSameMessage(final String expected) {
    emailManager = new EmailManagerImpl(eventManager, emailConfigurationStore, trustStore, defaults,
        capabilityRegistryProvider, secretsService);
    storeSmtpConfig("127.0.0.1", 1);
    EmailException refused = assertThrows(EmailException.class,
        () -> emailManager.sendVerification(smtpConfig("127.0.0.1", 1), PASSWORD_PLACEHOLDER, "a@example.com"));
    assertSanitized(refused, 1);
    assertThat(refused.getMessage(), org.hamcrest.Matchers.is(expected));
  }

  private static void assertSanitized(final EmailException e, final int port) {
    String all = e.getMessage() + " " + e.getCause();
    assertThat(all, not(containsString("SECRET-INTERNAL-BANNER")));
    assertThat(all, not(containsString("127.0.0.1")));
    assertThat(all, not(containsString(":" + port)));
    assertThat(all, not(containsString("refused")));
    assertThat(e.getCause(), org.hamcrest.Matchers.notNullValue());
  }
}
