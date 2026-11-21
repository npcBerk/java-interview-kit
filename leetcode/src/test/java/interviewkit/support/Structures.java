package interviewkit.support;

import interviewkit.common.ListNode;
import interviewkit.common.Node;
import interviewkit.common.TreeNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Builders and comparers for LeetCode inputs that don't map 1:1 to a literal. */
public final class Structures {
    private Structures() {}

    /** cycle(new int[] {3, 2, 0, -4}, 1): the tail links back to index 1; pos -1 means no cycle. */
    public static ListNode cycle(int[] values, int pos) {
        ListNode head = ListNode.of(values);
        if (pos < 0) return head;
        ListNode tail = head, target = null;
        for (int i = 0; tail != null; i++, tail = tail.next) {
            if (i == pos) target = tail;
            if (tail.next == null) break;
        }
        if (tail != null) tail.next = target;
        return head;
    }

    /** The first node with the given value (e.g. the p and q of a lowest-common-ancestor problem). */
    public static TreeNode find(TreeNode root, int val) {
        Deque<TreeNode> stack = new ArrayDeque<>();
        if (root != null) stack.push(root);
        while (!stack.isEmpty()) {
            TreeNode node = stack.pop();
            if (node.val == val) return node;
            if (node.right != null) stack.push(node.right);
            if (node.left != null) stack.push(node.left);
        }
        throw new IllegalArgumentException("no node with value " + val);
    }

    /** Inverse of Node.of: LeetCode's 1-indexed adjacency list of the graph reachable from node. */
    public static int[][] adjacency(Node node) {
        if (node == null) return new int[0][];
        Map<Integer, Node> seen = new TreeMap<>();
        Deque<Node> queue = new ArrayDeque<>();
        queue.add(node);
        seen.put(node.val, node);
        while (!queue.isEmpty()) {
            for (Node n : queue.poll().neighbors) {
                if (seen.putIfAbsent(n.val, n) == null) queue.add(n);
            }
        }
        int[][] out = new int[seen.size()][];
        int i = 0;
        for (Node n : seen.values()) out[i++] = n.neighbors.stream().mapToInt(x -> x.val).toArray();
        return out;
    }

    /** For "return the answer in any order": sorts every inner list and then the outer list. */
    public static <T extends Comparable<? super T>> List<List<T>> unordered(Collection<? extends Collection<T>> lists) {
        List<List<T>> out = new ArrayList<>();
        for (Collection<T> inner : lists) {
            List<T> copy = new ArrayList<>(inner);
            copy.sort(Comparator.naturalOrder());
            out.add(copy);
        }
        out.sort(Comparator.comparing(Object::toString));
        return out;
    }
}
