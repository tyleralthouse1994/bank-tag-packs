package com.banktagpacks;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.google.gson.Gson;
import com.google.inject.Guice;

import net.runelite.api.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.plugins.banktags.tabs.*;
import net.runelite.client.ui.*;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.AsyncBufferedImage;

import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.concurrent.ScheduledExecutorService;

import javax.swing.SwingUtilities;

/** Run the production entry points and verify that the bank owns the tab after plugin shutdown. */
public class PluginLifecycleTest {
    @Test
    public void startAddRestartAndViewNativeTag() throws Exception {
        NativeTabsTest fixture = new NativeTabsTest();
        fixture.setup();
        ClientToolbar toolbar = mock(ClientToolbar.class);
        OverlayManager overlays = mock(OverlayManager.class);
        ClientThread thread = mock(ClientThread.class);
        ScheduledExecutorService worker = mock(ScheduledExecutorService.class);
        doAnswer(
                        call -> {
                            call.<Runnable>getArgument(0).run();
                            return null;
                        })
                .when(worker)
                .execute(any(Runnable.class));
        doAnswer(
                        call -> {
                            call.<Runnable>getArgument(0).run();
                            return null;
                        })
                .when(thread)
                .invokeLater(any(Runnable.class));
        when(fixture.config.getRSProfileKey()).thenReturn("fixture");
        when(fixture.client.getGameState()).thenReturn(GameState.LOGGED_IN);
        when(fixture.client.getWidget(InterfaceID.Bankmain.ITEMS)).thenReturn(mock(Widget.class));
        when(fixture.client.getItemContainer(InventoryID.BANK))
                .thenReturn(mock(ItemContainer.class));
        when(fixture.items.getImage(anyInt())).thenReturn(mock(AsyncBufferedImage.class));
        BankTagPacksPlugin plugin =
                Guice.createInjector(
                                b -> {
                                    b.bind(Client.class).toProvider(() -> fixture.client);
                                    b.bind(ItemManager.class).toProvider(() -> fixture.items);
                                    b.bind(ConfigManager.class).toProvider(() -> fixture.config);
                                    b.bind(ClientThread.class).toProvider(() -> thread);
                                    b.bind(ClientToolbar.class).toProvider(() -> toolbar);
                                    b.bind(BankTagsService.class).toProvider(() -> fixture.core);
                                    b.bind(TabManager.class).toProvider(() -> fixture.tabs);
                                    b.bind(LayoutManager.class).toProvider(() -> fixture.layouts);
                                    b.bind(TagManager.class).toProvider(() -> fixture.tags);
                                    b.bind(BankTagPacksConfig.class)
                                            .toProvider(() -> new BankTagPacksConfig() {});
                                    b.bind(Gson.class).toProvider(() -> new Gson());
                                    b.bind(ScheduledExecutorService.class).toProvider(() -> worker);
                                    b.bind(OverlayManager.class).toProvider(() -> overlays);
                                })
                        .getInstance(BankTagPacksPlugin.class);
        for (int visit = 0; visit < 2; visit++) {
            plugin.startUp();
            SwingUtilities.invokeAndWait(() -> {});
            ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
            verify(toolbar, times(visit + 1)).addNavigation(nav.capture());
            LibraryPanel panel = (LibraryPanel) nav.getValue().getPanel();
            Catalog.Pack p = panel.c.all.get("b-barrows-iron");
            Planner.Stock sample = new Planner.Stock();
            sample.known = sample.open = true;
            for (Catalog.Slot row : p.slots) sample.bank.put(row.choices.get(0), row.amount);
            if (visit == 1) assertTrue(panel.links.names.containsKey(p.key));
            SwingUtilities.invokeAndWait(
                    () -> {
                        panel.stock = sample;
                        panel.tabClick(p);
                    });
            SwingUtilities.invokeAndWait(() -> {});
            String tag = panel.links.names.get(p.key);
            assertNotNull(tag);
            assertArrayEquals(
                    panel.links.saved.get(p.key), fixture.layouts.loadLayout(tag).getLayout());
            assertTrue(panel.links.targets.containsKey(p.key));
            SwingUtilities.invokeAndWait(plugin::shutDown);
            assertEquals(1, fixture.tabs.getTabs().size());
            assertNotNull(fixture.tabs.find(tag));
            assertTrue(fixture.tags.getItemsForTag(tag).contains(p.icon()));
        }
        verify(overlays, times(2)).add(any(PackOverlay.class));
        verify(overlays, times(2)).remove(any(PackOverlay.class));
    }
}
