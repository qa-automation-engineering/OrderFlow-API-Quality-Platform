package io.orderflow.order;

import io.orderflow.domain.OrderRequest;
import io.orderflow.domain.OrderSaga.Status;
import io.orderflow.runtime.QueryPage;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class OrderQueries {
    private final JdbcTemplate db;
    private final InventoryQueryClient inventory;
    public OrderQueries(JdbcTemplate db,InventoryQueryClient inventory){this.db=db;this.inventory=inventory;}
    public record Quote(String sku,int quantity,long unitPrice,long total,long available,boolean sufficient){}
    public Quote quote(OrderRequest input){
        var stock=inventory.get(input.sku());
        return new Quote(input.sku(),input.quantity(),input.unitPrice(),input.total(),stock.available(),stock.available()>=input.quantity());
    }
    public List<OrderService.Order> search(String owner,Status status,QueryPage page){
        return db.query("select * from orders where owner=? and status=? order by created_at desc,id limit ? offset ?",
            OrderService.MAPPER,owner,status.name(),page.limit(),page.offset());
    }
    public List<Map<String,Object>> summary(String owner){
        return db.queryForList("select status,count(*) as count,coalesce(sum(quantity::bigint*unit_price),0) as total from orders where owner=? group by status order by status",owner);
    }
}
